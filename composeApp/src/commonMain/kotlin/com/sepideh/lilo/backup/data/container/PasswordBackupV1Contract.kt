package com.sepideh.lilo.backup.data.container

import com.sepideh.lilo.backup.data.container.model.BackupEntry

/**
 *     Passwords v1 → entries in payload order
 *     ├── 0x01  Service entries
 *     ├── 0x02  Password entries
 *     └── 0xFF  Summary body (12 bytes)
 *         | exported services (4) | original passwords (4) | omitted passwords (4) |
 *
 * Keep released entry identifiers and ordering rules stable so older backups remain readable.
 * The feature decoder owns the contents of each body.
 */
internal object PasswordBackupV1Contract {
    const val SERVICE_ENTRY_TYPE = 0x01
    const val PASSWORD_ENTRY_TYPE = 0x02

    /**
     * The summary contains three unsigned 32-bit integers in this order:
     * 1. Total number of exported services.
     * 2. Total number of passwords before export.
     * 3. Number of passwords omitted due to confirmed permanent key loss.
     *
     * Exported password count = original count - omitted count.
     */
    private const val SUMMARY_COUNT_FIELDS = 3

    const val SUMMARY_BYTES = SUMMARY_COUNT_FIELDS * UInt.SIZE_BYTES

    fun acceptsEntry(type: Int, size: Int, previousType: Int?): Boolean = when (type) {
        // Services precede passwords.
        SERVICE_ENTRY_TYPE -> previousType == null || previousType == SERVICE_ENTRY_TYPE
        PASSWORD_ENTRY_TYPE -> true
        BackupEntry.SUMMARY -> size == SUMMARY_BYTES
        else -> false
    }
}
