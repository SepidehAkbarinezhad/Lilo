package com.sepideh.lilo.backup.data.container

import com.sepideh.lilo.backup.data.container.exception.BackupContainerException
import com.sepideh.lilo.backup.data.container.model.BackupEntry
import com.sepideh.lilo.backup.data.container.model.BackupFeatureHeader
import com.sepideh.lilo.backup.data.crypto.BackupSource

/**
 *     Write: feature header → (entry header → body)* → summary header → summary body
 *            BackupPayloadSource → BackupCrypto → encrypted frames
 *
 * Provides the unencrypted backup payload in the defined binary format.
 * Supplies the feature header, entry headers, and entry bodies
 * incrementally to the encryption process without loading the entire
 * payload into memory.
 */
internal class BackupPayloadSource(
    private val featureHeader: BackupFeatureHeader,
    private val nextEntry: suspend () -> BackupEntry?,
) : BackupSource {
    private var part = BackupPayloadFraming.encodeFeatureHeader(featureHeader)
    private var position = 0
    private var pendingBody: ByteArray? = null
    private var previousType: Int? = null

    override suspend fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (position == part.size && !advance()) return -1
        val count = minOf(length, part.size - position)
        part.copyInto(buffer, offset, position, position + count)
        position += count
        if (position == part.size) part.fill(0)
        return count
    }

    private suspend fun advance(): Boolean {
        val body = pendingBody
        if (body != null) {
            part = body
            pendingBody = null
        } else {
            val entry = nextEntry()
            if (entry == null) {
                if (previousType != BackupEntry.SUMMARY) throw BackupContainerException.InvalidPayload()
                return false
            }
            // Take ownership before validation so an invalid body is also wiped on exit.
            pendingBody = entry.body
            part = BackupPayloadFraming.encodeEntryHeader(featureHeader.format, previousType, entry)
            previousType = entry.type
        }
        position = 0
        return true
    }

    fun clear() {
        part.fill(0)
        pendingBody?.fill(0)
    }
}
