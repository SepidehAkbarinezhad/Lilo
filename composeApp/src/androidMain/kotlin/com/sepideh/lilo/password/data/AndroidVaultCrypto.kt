package com.sepideh.lilo.password.data

import com.sepideh.lilo.password.data.local.PasswordDao
import com.sepideh.lilo.password.domain.crypto.DeviceLockRequiredException
import com.sepideh.lilo.password.domain.crypto.PasswordUnlockRequest
import com.sepideh.lilo.password.domain.crypto.SealedPassword
import com.sepideh.lilo.password.domain.crypto.VaultKeyUnavailableException

import android.app.KeyguardManager
import android.content.Context
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyInfo
import android.security.keystore.KeyProperties
import android.security.keystore.UserNotAuthenticatedException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PrivateKey
import java.security.spec.X509EncodedKeySpec
import javax.crypto.Cipher

// Initial candidate for newly generated V2 keys, pending device/UX evaluation.
// Changing this value does not change the policy of an existing Keystore key.
private const val TIMED_AUTHENTICATION_SECONDS = 30

class AndroidVaultCrypto(
    private val context: Context,
    private val dao: PasswordDao,
) : SessionVaultCrypto() {
    data class UnlockOperation(val cipher: Cipher, val input: ByteArray, val recordId: String)
    private val writes = Mutex()
    private val keystore get() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    private fun requireScreenLock() {
        if (!context.getSystemService(KeyguardManager::class.java).isDeviceSecure) throw DeviceLockRequiredException()
    }

    override suspend fun seal(plaintext: ByteArray, recordId: String): SealedPassword =
        seal(plaintext, recordId, PasswordWrappingKeyId.ANDROID_RSA_V2, allowCreation = true)

    override suspend fun seal(plaintext: ByteArray, recordId: String, wrappingKeyId: String): SealedPassword =
        seal(plaintext, recordId, wrappingKeyId, allowCreation = false)

    private suspend fun seal(
        plaintext: ByteArray,
        recordId: String,
        wrappingKeyId: String,
        allowCreation: Boolean,
    ): SealedPassword = withContext(Dispatchers.IO) {
        writes.withLock {
            require(recordId.isNotBlank())
            AndroidPasswordCipher.validateWrappingKeyId(wrappingKeyId)
            requireScreenLock()
            val store = keystore
            if (!store.containsAlias(wrappingKeyId)) {
                // V1 and existing-record writes are lookup-only. A missing V2 may be
                // created only after the migrated database confirms no dependent rows.
                // Query failures propagate; legacy public-key marker files are unused.
                if (!allowCreation || wrappingKeyId != PasswordWrappingKeyId.ANDROID_RSA_V2 ||
                    dao.hasWrappingKeyReferences(wrappingKeyId)) throw VaultKeyUnavailableException()
                val spec = KeyGenParameterSpec.Builder(wrappingKeyId, KeyProperties.PURPOSE_DECRYPT)
                    .setKeySize(2048).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_RSA_OAEP)
                    .setDigests(KeyProperties.DIGEST_SHA256, KeyProperties.DIGEST_SHA1)
                    .setUserAuthenticationRequired(true)
                if (Build.VERSION.SDK_INT >= 30) spec.setUserAuthenticationParameters(TIMED_AUTHENTICATION_SECONDS,
                    KeyProperties.AUTH_BIOMETRIC_STRONG or KeyProperties.AUTH_DEVICE_CREDENTIAL)
                else spec.setUserAuthenticationValidityDurationSeconds(TIMED_AUTHENTICATION_SECONDS)
                KeyPairGenerator.getInstance("RSA", "AndroidKeyStore").apply { initialize(spec.build()) }.generateKeyPair()
            }
            val key = privateKey(store, wrappingKeyId)
            authenticationPolicy(key)
            val encoded = store.getCertificate(wrappingKeyId)?.publicKey?.encoded ?: throw VaultKeyUnavailableException()
            val publicKey = KeyFactory.getInstance("RSA").generatePublic(X509EncodedKeySpec(encoded))
            requireUsablePrivateKey(key)
            AndroidPasswordCipher.seal(publicKey, plaintext, recordId, wrappingKeyId)
        }
    }

    private fun privateKey(store: KeyStore, wrappingKeyId: String): PrivateKey {
        AndroidPasswordCipher.validateWrappingKeyId(wrappingKeyId)
        return store.getKey(wrappingKeyId, null) as? PrivateKey ?: throw VaultKeyUnavailableException()
    }

    /** OS upgrades retain key policy; neither the alias nor the current OS determines authentication. */
    fun authenticationPolicy(wrappingKeyId: String): KeyInfo = authenticationPolicy(privateKey(keystore, wrappingKeyId))

    private fun authenticationPolicy(key: PrivateKey): KeyInfo {
        if (key.algorithm != KeyProperties.KEY_ALGORITHM_RSA) throw VaultKeyUnavailableException()
        val info = KeyFactory.getInstance(key.algorithm, "AndroidKeyStore").getKeySpec(key, KeyInfo::class.java)
        // An unexpected unauthenticated key must never become an implicit quick-access mode.
        if (!info.isUserAuthenticationRequired || info.keySize != 2048 ||
            info.purposes and KeyProperties.PURPOSE_DECRYPT == 0) throw VaultKeyUnavailableException()
        // V1 may have either historical policy. V2 must be timed, but its creation
        // timeout remains provisional; validate the policy rather than an exact duration.
        if (info.keystoreAlias == PasswordWrappingKeyId.ANDROID_RSA_V2 &&
            info.userAuthenticationValidityDurationSeconds <= 0) throw VaultKeyUnavailableException()
        if (Build.VERSION.SDK_INT >= 30) {
            val supported = KeyProperties.AUTH_BIOMETRIC_STRONG or KeyProperties.AUTH_DEVICE_CREDENTIAL
            if (info.userAuthenticationType == 0 || info.userAuthenticationType and supported.inv() != 0) {
                throw VaultKeyUnavailableException()
            }
        } else if (info.userAuthenticationValidityDurationSeconds <= 0) {
            // All keys Lilo created before Android 11 use timed device credentials.
            throw VaultKeyUnavailableException()
        }
        return info
    }

    private fun requireUsablePrivateKey(key: PrivateKey) {
        val probe = Cipher.getInstance("RSA/ECB/OAEPPadding")
        try {
            // Public-key encryption can succeed after private-key invalidation.
            // Only ordinary authentication expiry is acceptable here; all other errors block saving.
            probe.init(Cipher.DECRYPT_MODE, key, AndroidPasswordCipher.oaep)
        } catch (_: UserNotAuthenticatedException) {
            // Saving does not unwrap secrets and must not require a new authentication prompt.
        }
    }

    fun prepareUnlock(request: PasswordUnlockRequest): UnlockOperation {
        require(request.id.isNotBlank())
        AndroidPasswordCipher.validateRecord(request.sealed)
        requireScreenLock()
        val key = privateKey(keystore, request.sealed.wrappingKeyId)
        authenticationPolicy(key)
        val cipher = Cipher.getInstance("RSA/ECB/OAEPPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, AndroidPasswordCipher.oaep)
        return UnlockOperation(cipher, request.sealed.wrappedKey.copyOf(), request.id)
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
