package com.sepideh.lilo.backup.data.container

import com.sepideh.lilo.backup.data.container.exception.BackupContainerException
import com.sepideh.lilo.backup.data.container.model.BackupEntry
import com.sepideh.lilo.backup.data.container.model.BackupFeatureFormat
import com.sepideh.lilo.backup.data.container.model.BackupFeatureHeader

/**
 * File format 1 uses big-endian integers and byte lengths throughout.
 *
 *     .lilo → encrypted payload (shown after decryption)
 *     ├── Feature header (11 bytes)
 *     │   | feature ID (1) | featureDataModelVersion (2) | createdAtEpochMillis (8) |
 *     ├── Feature entries
 *     │   | type (1) | body length (4) | body (variable) |
 *     └── Export summary
 *         | 0xFF (1) | body length (4) | feature-specific counts |
 *
 * Encodes and decodes headers and checks entry structure before allocating a body.
 */
internal object BackupPayloadFraming {
    private const val FEATURE_ID_OFFSET = 0
    private const val MODEL_VERSION_OFFSET = FEATURE_ID_OFFSET + 1
    private const val CREATED_AT_OFFSET = MODEL_VERSION_OFFSET + UShort.SIZE_BYTES
    const val FEATURE_HEADER_BYTES = CREATED_AT_OFFSET + Long.SIZE_BYTES

    private const val ENTRY_TYPE_OFFSET = 0
    private const val ENTRY_SIZE_OFFSET = ENTRY_TYPE_OFFSET + 1
    const val ENTRY_HEADER_BYTES = ENTRY_SIZE_OFFSET + UInt.SIZE_BYTES

    // Provisional allocation bound per entry. Historical free-text fields have no schema
    // byte limit. Reject oversize bodies explicitly and review the limit with the feature codec.
    private const val MAX_ENTRY_BYTES = 1024 * 1024

    fun encodeFeatureHeader(featureHeader: BackupFeatureHeader): ByteArray = ByteArray(FEATURE_HEADER_BYTES).apply {
        this[FEATURE_ID_OFFSET] = featureHeader.format.feature.id.toByte()
        putNumber(MODEL_VERSION_OFFSET, UShort.SIZE_BYTES, featureHeader.format.featureDataModelVersion.toLong())
        putNumber(CREATED_AT_OFFSET, Long.SIZE_BYTES, featureHeader.createdAtEpochMillis)
    }

    fun decodeFeatureHeader(bytes: ByteArray): BackupFeatureHeader {
        val featureId = bytes.unsignedByte(FEATURE_ID_OFFSET)
        val featureDataModelVersion = bytes.number(MODEL_VERSION_OFFSET, UShort.SIZE_BYTES).toInt()
        val formats = BackupFeatureFormat.entries
        if (formats.none { it.feature.id == featureId }) throw BackupContainerException.UnsupportedFeature()
        val format = formats.firstOrNull {
            it.feature.id == featureId && it.featureDataModelVersion == featureDataModelVersion
        } ?: throw BackupContainerException.UnsupportedFeatureDataModel()
        return BackupFeatureHeader(format, bytes.number(CREATED_AT_OFFSET, Long.SIZE_BYTES))
    }

    fun encodeEntryHeader(format: BackupFeatureFormat, previousType: Int?, entry: BackupEntry): ByteArray {
        val size = entry.body.size.toLong()
        validateEntry(format, previousType, entry.type, size)
        return ByteArray(ENTRY_HEADER_BYTES).apply {
            this[ENTRY_TYPE_OFFSET] = entry.type.toByte()
            putNumber(ENTRY_SIZE_OFFSET, UInt.SIZE_BYTES, size)
        }
    }

    fun decodeEntryHeader(format: BackupFeatureFormat, previousType: Int?, bytes: ByteArray): BackupEntry {
        val type = bytes.unsignedByte(ENTRY_TYPE_OFFSET)
        // Keep the entire unsigned 32-bit range until the length is checked, before allocation.
        val size = bytes.number(ENTRY_SIZE_OFFSET, UInt.SIZE_BYTES)
        validateEntry(format, previousType, type, size)
        return BackupEntry(type, ByteArray(size.toInt()))
    }

    private fun validateEntry(format: BackupFeatureFormat, previousType: Int?, type: Int, size: Long) {
        if (size > MAX_ENTRY_BYTES) throw BackupContainerException.EntryTooLarge()
        if (previousType == BackupEntry.SUMMARY || size == 0L) {
            throw BackupContainerException.InvalidPayload()
        }
        val accepted = when (format) {
            BackupFeatureFormat.PasswordsV1 -> PasswordBackupV1Contract.acceptsEntry(type, size.toInt(), previousType)
        }
        if (!accepted) throw BackupContainerException.InvalidPayload()
    }

    private fun ByteArray.unsignedByte(index: Int): Int = this[index].toInt() and 0xff

    private fun ByteArray.number(offset: Int, width: Int): Long {
        var value = 0L
        for (index in offset until offset + width) {
            value = (value shl 8) or unsignedByte(index).toLong()
        }
        return value
    }

    private fun ByteArray.putNumber(offset: Int, width: Int, value: Long) {
        for (index in 0 until width) {
            this[offset + index] = (value ushr (8 * (width - index - 1))).toByte()
        }
    }
}
