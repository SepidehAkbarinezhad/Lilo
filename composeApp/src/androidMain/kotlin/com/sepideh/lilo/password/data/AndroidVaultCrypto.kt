package com.sepideh.lilo.password.data

import android.content.Context
import android.security.keystore.KeyInfo
import com.sepideh.lilo.password.data.crypto.WrappingKeyLifecycle
import com.sepideh.lilo.password.domain.crypto.PasswordUnlockRequest
import com.sepideh.lilo.password.domain.crypto.SealedPassword
import com.sepideh.lilo.password.domain.crypto.VaultKeyUnavailableException
import com.sepideh.lilo.password.domain.crypto.VaultLockedException
import com.sepideh.lilo.password.domain.crypto.VaultSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest
import java.security.PrivateKey
import javax.crypto.Cipher

internal class AndroidVaultCrypto(
    private val keys: AndroidWrappingKeys,
    private val lifecycle: WrappingKeyLifecycle,
) : SessionVaultCrypto() {
    data class UnlockOperation(val cipher: Cipher, val input: ByteArray, val recordId: String)

    override suspend fun seal(plaintext: ByteArray, recordId: String): SealedPassword = withContext(Dispatchers.IO) {
        require(recordId.isNotBlank())
        val key = lifecycle.selectForWriting(forNewPassword = true)
        AndroidPasswordCipher.seal(keys.wrappingPair(key).public, plaintext, recordId, key.id)
    }

    override suspend fun seal(plaintext: ByteArray, recordId: String, wrappingKeyId: String): SealedPassword = withContext(Dispatchers.IO) {
        require(recordId.isNotBlank())
        val key = lifecycle.resolve(wrappingKeyId)
        AndroidPasswordCipher.seal(keys.wrappingPair(key).public, plaintext, recordId, key.id)
    }

    override suspend fun tryRewrapForMigration(
        record: SealedPassword,
        recordId: String,
        expectedSession: VaultSession,
    ): SealedPassword? {
        // Both historical V1 policies are eligible; actual target private-key use decides authorization.
        if (record.wrappingKeyId != PasswordWrappingKeyId.ANDROID_RSA_V1) return null
        AndroidPasswordCipher.validateRecord(record)
        return withContext(Dispatchers.IO) {
            currentCoroutineContext().ensureActive()
            if (session.value != expectedSession) throw VaultLockedException()
            val target = lifecycle.selectForWriting(forNewPassword = false)
            val pair = keys.wrappingPair(target)
            val reader = Cipher.getInstance("RSA/ECB/OAEPPadding").apply {
                // No prompt: an expired or incompatible authorization simply fails this attempt.
                init(Cipher.DECRYPT_MODE, pair.private, AndroidPasswordCipher.oaep)
            }
            withKey(recordId, expectedSession) { key ->
                currentCoroutineContext().ensureActive()
                val writer = Cipher.getInstance("RSA/ECB/OAEPPadding").apply {
                    init(Cipher.ENCRYPT_MODE, pair.public, AndroidPasswordCipher.oaep)
                }
                val wrappedKey = writer.doFinal(key)
                val recovered = reader.doFinal(wrappedKey)
                try {
                    // Public-key encryption alone cannot prove private-key usability or pairing.
                    // Persist only after the selected private key recovers the identical AES key.
                    if (!MessageDigest.isEqual(key, recovered)) throw VaultKeyUnavailableException()
                    record.copy(wrappedKey = wrappedKey, wrappingKeyId = target.id)
                } finally { recovered.fill(0) }
            }
        }
    }

    // Resolve once before the prompt. Timed keys initialize their operation after confirmation,
    // while per-operation keys bind this same private key's cipher to the biometric prompt.
    inner class UnlockKey(
        val policy: KeyInfo,
        private val privateKey: PrivateKey,
        private val request: PasswordUnlockRequest,
    ) {
        fun prepareOperation(): UnlockOperation {
            keys.requireDeviceSecurity()
            val cipher = Cipher.getInstance("RSA/ECB/OAEPPadding")
            cipher.init(Cipher.DECRYPT_MODE, privateKey, AndroidPasswordCipher.oaep)
            return UnlockOperation(cipher, request.sealed.wrappedKey.copyOf(), request.id)
        }
    }

    suspend fun resolveUnlock(request: PasswordUnlockRequest): UnlockKey = withContext(Dispatchers.IO) {
        require(request.id.isNotBlank())
        AndroidPasswordCipher.validateRecord(request.sealed)
        val (privateKey, policy) = keys.unlockKey(lifecycle.resolve(request.sealed.wrappingKeyId))
        UnlockKey(policy, privateKey, request)
    }

    fun completeUnlock(operation: UnlockOperation) {
        try {
            val key = operation.cipher.doFinal(operation.input)
            try { require(key.size == 32); acceptAuthenticatedKey(key, operation.recordId) }
            finally { key.fill(0) }
        } finally { operation.input.fill(0) }
    }

    override suspend fun decrypt(key: ByteArray, record: SealedPassword, aad: ByteArray): ByteArray = withContext(Dispatchers.IO) {
        AndroidPasswordCipher.decrypt(key, record, aad)
    }
}

fun passwordDirectory(context: Context): File = File(context.noBackupFilesDir, "passwords").also {
    check(it.isDirectory || it.mkdirs())
}
