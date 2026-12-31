package com.sepideh.lilo.backup.data.container

import com.sepideh.lilo.backup.data.container.exception.BackupContainerException
import com.sepideh.lilo.backup.data.container.model.BackupEntry
import com.sepideh.lilo.backup.data.container.model.BackupFeatureHeader
import com.sepideh.lilo.backup.data.crypto.BackupCrypto
import com.sepideh.lilo.backup.data.crypto.BackupSink
import com.sepideh.lilo.backup.data.crypto.BackupSource
import com.sepideh.lilo.backup.data.crypto.fillBuffer
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal const val BACKUP_FILE_EXTENSION = ".lilo"

/**
 *     .lilo file
 *     ├── Public header          BackupPublicHeader
 *     ├── Cryptographic header   BackupCrypto
 *     └── Encrypted payload      BackupCrypto
 *         ├── Feature header
 *         ├── Feature entries
 *         └── Export summary
 *
 * Owns the passphrase bytes even when public header I/O fails before crypto takes over.
 */
internal class BackupContainerCodec(private val crypto: BackupCrypto) {
    /**
     * [nextEntry] transfers ownership of each body and returns null after the summary.
     * Discard any output if the operation fails or is cancelled.
     */
    suspend fun write(
        passphrase: ByteArray,
        featureHeader: BackupFeatureHeader,
        sink: BackupSink,
        nextEntry: suspend () -> BackupEntry?,
    ) {
        val payload = BackupPayloadSource(featureHeader, nextEntry)
        try {
            currentCoroutineContext().ensureActive()
            val publicHeader = BackupPublicHeader.encode()
            sink.write(publicHeader, publicHeader.size)
            // BackupCrypto writes its own salt and Secretstream header immediately after this.
            crypto.encrypt(passphrase, publicHeader, payload, sink)
        } finally {
            passphrase.fill(0)
            payload.clear()
        }
    }

    /**
     * Consume each body inside [onEntry]. Its bytes are cleared when the callback returns.
     * Entries are provisional until this function returns successfully, including validation
     * of the logical summary, authenticated FINAL frame and physical end of input.
     */
    suspend fun read(
        passphrase: ByteArray,
        source: BackupSource,
        onEntry: suspend (BackupFeatureHeader, BackupEntry) -> Unit,
    ) {
        val payload = BackupPayloadSink(onEntry)
        try {
            val publicHeader = ByteArray(BackupPublicHeader.sizeBytes)
            if (source.fillBuffer(publicHeader) != publicHeader.size) throw BackupContainerException.InvalidHeader()
            BackupPublicHeader.validate(publicHeader)
            // Authenticate the original bytes, including both version selectors.
            crypto.decrypt(passphrase, publicHeader, source, payload)
            payload.requireComplete()
        } finally {
            passphrase.fill(0)
            payload.clear()
        }
    }
}
