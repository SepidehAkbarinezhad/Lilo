package com.sepideh.lilo.password.domain.crypto

import kotlinx.coroutines.flow.StateFlow

/** Authentication and key storage stay in platform implementations. */
interface VaultCrypto {
    val session: StateFlow<VaultSession>
    val unlocked: Boolean get() = session.value.unlocked
    val generation: Long get() = session.value.generation
    fun lock()
    suspend fun seal(plaintext: ByteArray, recordId: String): SealedPassword
    /**
     * Reseals an existing record without changing its wrapping key. Platforms with one
     * key retain their existing sealing path; key migration is a separate operation.
     */
    suspend fun seal(plaintext: ByteArray, recordId: String, wrappingKeyId: String): SealedPassword =
        seal(plaintext, recordId).also {
            if (it.wrappingKeyId != wrappingKeyId) throw VaultKeyUnavailableException()
        }

    suspend fun open(record: SealedPassword, recordId: String): ByteArray

    /**
     * Called only after authenticated decryption in [expectedSession]. Returns a verified
     * replacement wrapping without exposing the AES key or requesting authentication.
     * Null means no migration is available; platforms without migration retain their behavior.
     */
    suspend fun tryRewrapForMigration(
        record: SealedPassword,
        recordId: String,
        expectedSession: VaultSession,
    ): SealedPassword? = null
}
