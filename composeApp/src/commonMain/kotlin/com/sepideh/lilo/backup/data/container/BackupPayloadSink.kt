package com.sepideh.lilo.backup.data.container

import com.sepideh.lilo.backup.data.container.exception.BackupContainerException
import com.sepideh.lilo.backup.data.container.model.BackupEntry
import com.sepideh.lilo.backup.data.container.model.BackupFeatureHeader
import com.sepideh.lilo.backup.data.crypto.BackupSink
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/**
 *     Read: encrypted frames → BackupCrypto → BackupPayloadSink
 *           feature header → (entry header → body → onEntry)* → completed summary
 *
 * A decrypted chunk can split any field or contain several complete entries.
 * The summary also reaches onEntry before the final completion check.
 */
internal class BackupPayloadSink(
    private val onEntry: suspend (BackupFeatureHeader, BackupEntry) -> Unit,
) : BackupSink {
    private val entryHeader = ByteArray(BackupPayloadFraming.ENTRY_HEADER_BYTES)
    private var part = ByteArray(BackupPayloadFraming.FEATURE_HEADER_BYTES)
    private var position = 0
    private var featureHeader: BackupFeatureHeader? = null
    private var entry: BackupEntry? = null
    private var previousType: Int? = null

    override suspend fun write(buffer: ByteArray, length: Int) {
        var offset = 0
        while (offset < length) {
            currentCoroutineContext().ensureActive()
            if (previousType == BackupEntry.SUMMARY) throw BackupContainerException.InvalidPayload()
            val count = minOf(length - offset, part.size - position)
            buffer.copyInto(part, position, offset, offset + count)
            position += count
            offset += count
            if (position == part.size) consumePart()
        }
    }

    private suspend fun consumePart() {
        val feature = featureHeader
        val current = entry
        when {
            feature == null -> {
                featureHeader = BackupPayloadFraming.decodeFeatureHeader(part)
                part.fill(0)
                part = entryHeader
            }
            current == null -> {
                val next = BackupPayloadFraming.decodeEntryHeader(feature.format, previousType, entryHeader)
                entry = next
                part = next.body
            }
            else -> {
                onEntry(feature, current)
                current.body.fill(0)
                previousType = current.type
                entry = null
                part = entryHeader
            }
        }
        position = 0
    }

    fun requireComplete() {
        // Only a fully consumed summary can set previousType to SUMMARY.
        if (previousType != BackupEntry.SUMMARY) throw BackupContainerException.InvalidPayload()
    }

    fun clear() {
        part.fill(0)
        entryHeader.fill(0)
    }
}
