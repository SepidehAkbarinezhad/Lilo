package com.sepideh.lilo.backup.data.crypto

import com.sepideh.lilo.backup.data.crypto.exception.InvalidBackupStreamException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Fill up to [length] bytes starting at [offset]. Return -1 only at physical EOF. */
internal fun interface BackupSource {
    suspend fun read(buffer: ByteArray, offset: Int, length: Int): Int
}

/** Consume [length] bytes before returning. The caller reuses and clears the buffer. */
internal fun interface BackupSink {
    suspend fun write(buffer: ByteArray, length: Int)
}

/**
 *     .lilo → cryptographic header (40 bytes) → encrypted payload
 *     Header   | Argon2id salt (16) | Secretstream header (24) |
 *     Payload  | zero or more MESSAGE frames | one FINAL frame |
 *
 * The header is unencrypted. Frame boundaries are independent of logical entry boundaries.
 * Takes ownership of the passphrase bytes (exact UTF-8) and clears them even on failure.
 * The outer format supplies its serialized public header as associated data. Plaintext
 * delivered during decryption is provisional until the whole operation succeeds.
 */
internal class BackupCrypto(private val sodium: BackupSodium) {
    // Keep concurrent callers from multiplying the native Argon2id memory budget.
    private val derivation = Mutex()

    suspend fun encrypt(passphrase: ByteArray, associatedData: ByteArray, source: BackupSource, sink: BackupSink) =
        process(passphrase, associatedData, source, sink, encrypt = true)

    suspend fun decrypt(passphrase: ByteArray, associatedData: ByteArray, source: BackupSource, sink: BackupSink) =
        process(passphrase, associatedData, source, sink, encrypt = false)

    private suspend fun process(
        passphrase: ByteArray,
        associatedData: ByteArray,
        source: BackupSource,
        sink: BackupSink,
        encrypt: Boolean,
    ) {
        try {
            require(passphrase.size in 1..4096 && associatedData.size <= 4096)
            withContext(Dispatchers.Default) {
                val cryptoHeader = ByteArray(SALT_BYTES + STREAM_HEADER_BYTES)
                if (!encrypt && source.fillBuffer(cryptoHeader) != cryptoHeader.size) throw InvalidBackupStreamException()
                val aad = associatedData.copyOf()
                val input = ByteArray(if (encrypt) CHUNK_BYTES else CHUNK_BYTES + OVERHEAD)
                val output = ByteArray(if (encrypt) CHUNK_BYTES + OVERHEAD else CHUNK_BYTES)
                val state = derivation.withLock {
                    currentCoroutineContext().ensureActive()
                    sodium.initialize(passphrase, cryptoHeader, encrypt)
                }
                try {
                    passphrase.fill(0)
                    // A native KDF call cannot be interrupted by coroutine cancellation.
                    currentCoroutineContext().ensureActive()
                    if (encrypt) sink.write(cryptoHeader, cryptoHeader.size)
                    while (true) {
                        val size = source.fillBuffer(input)
                        if (!encrypt && size < OVERHEAD) throw InvalidBackupStreamException()
                        // Only the last frame is short. Exact multiples, including empty
                        // input, end with an authenticated empty FINAL frame.
                        val final = size < input.size
                        currentCoroutineContext().ensureActive()
                        val success = sodium.transform(state, input, size, output, aad, encrypt, final)
                        if (encrypt) input.fill(0, 0, size)
                        currentCoroutineContext().ensureActive()
                        if (!success) {
                            check(!encrypt) { "Backup encryption failed" }
                            throw InvalidBackupStreamException()
                        }
                        val written = if (encrypt) size + OVERHEAD else size - OVERHEAD
                        if (written > 0) sink.write(output, written)
                        if (!encrypt) output.fill(0, 0, written)
                        currentCoroutineContext().ensureActive()
                        if (final) break
                    }
                } finally {
                    state.fill(0)
                    input.fill(0)
                    output.fill(0)
                }
            }
        } finally {
            passphrase.fill(0)
        }
    }

    private companion object {
        const val SALT_BYTES = 16
        const val STREAM_HEADER_BYTES = 24
        const val CHUNK_BYTES = 64 * 1024
        const val OVERHEAD = 17
    }
}

/** Both the public header and encrypted frames may arrive in short reads. */
internal suspend fun BackupSource.fillBuffer(buffer: ByteArray): Int {
    var offset = 0
    while (offset < buffer.size) {
        currentCoroutineContext().ensureActive()
        val count = read(buffer, offset, buffer.size - offset)
        currentCoroutineContext().ensureActive()
        if (count == -1) break
        check(count in 1..(buffer.size - offset)) { "Invalid backup source read" }
        offset += count
    }
    return offset
}
