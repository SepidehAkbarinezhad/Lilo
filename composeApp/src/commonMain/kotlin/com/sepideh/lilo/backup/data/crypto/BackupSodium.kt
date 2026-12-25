package com.sepideh.lilo.backup.data.crypto

/** The opaque state contains key material. Keep it private to one operation and wipe it on exit. */
internal interface BackupSodium {
    /**
     * Generate or consume the salt and Secretstream header. Provisional profile for both
     * platforms: Argon2id 1.3, 3 passes, 64 MiB, 1 lane, 32-byte output.
     */
    fun initialize(passphrase: ByteArray, header: ByteArray, encrypt: Boolean): ByteArray

    /** On decryption verify both authentication and the expected MESSAGE or FINAL tag. */
    fun transform(
        state: ByteArray,
        input: ByteArray,
        size: Int,
        output: ByteArray,
        associatedData: ByteArray,
        encrypt: Boolean,
        final: Boolean,
    ): Boolean
}
