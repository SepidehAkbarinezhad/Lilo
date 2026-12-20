package com.sepideh.lilo.password.data

import android.app.KeyguardManager
import android.content.Context
import android.os.Build
import android.os.UserManager
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyInfo
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import android.security.keystore.UserNotAuthenticatedException
import com.sepideh.lilo.password.data.crypto.PlatformWrappingKeys
import com.sepideh.lilo.password.data.crypto.model.WrappingKey
import com.sepideh.lilo.password.data.crypto.model.WrappingKeyInspection
import com.sepideh.lilo.password.data.crypto.model.WrappingKeyPolicy
import com.sepideh.lilo.password.domain.crypto.DeviceLockRequiredException
import com.sepideh.lilo.password.domain.crypto.VaultKeyUnavailableException
import com.sepideh.lilo.password.domain.crypto.VaultLockedException
import java.security.GeneralSecurityException
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.ProviderException
import java.security.PublicKey
import java.security.interfaces.RSAKey
import java.security.spec.X509EncodedKeySpec
import javax.crypto.Cipher

// Provisional timeout for newly generated keys. KeyInfo describes each existing key.
private const val TIMED_AUTHENTICATION_SECONDS = 30

internal class AndroidWrappingKeys(private val context: Context) : PlatformWrappingKeys {
    override val historicalKey = WrappingKey.Historical.ANDROID_V1
    override val creationPolicy = WrappingKeyPolicy.ANDROID_TIMED
    override fun supportsPolicy(policy: WrappingKeyPolicy) = policy == WrappingKeyPolicy.ANDROID_TIMED

    fun requireDeviceSecurity() {
        val keyguard = context.getSystemService(KeyguardManager::class.java)
        if (!keyguard.isDeviceSecure) throw DeviceLockRequiredException()
        if (keyguard.isDeviceLocked || !context.getSystemService(UserManager::class.java).isUserUnlocked) throw VaultLockedException()
    }

    private fun openStore(): KeyStore {
        requireDeviceSecurity()
        return KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
    }

    override suspend fun inspectForWriting(key: WrappingKey.Generated, verifiedCandidateId: String?): WrappingKeyInspection {
        val id = key.id
        require(PasswordWrappingKeyId.isGenerated(id) && supportsPolicy(key.policy))
        val store = openStore()
        try {
            val native = store.getKey(id, null)
            if (native != null) {
                val privateKey = native as? PrivateKey ?: throw VaultKeyUnavailableException()
                authenticationPolicy(privateKey, id, key.policy)
                val public = publicKey(store, id, privateKey)
                requireUsablePrivateKey(privateKey)
                return WrappingKeyInspection.Usable(fingerprint(public))
            }
        } catch (failure: Exception) {
            if (failure !is GeneralSecurityException && failure !is ProviderException) throw failure
            // Some providers wrap native exceptions. A bare UnrecoverableKeyException,
            // message text, and ordinary auth expiry are insufficient evidence of loss.
            val permanent = generateSequence<Throwable>(failure) { it.cause }.any {
                it is KeyPermanentlyInvalidatedException || (Build.VERSION.SDK_INT >= 33 &&
                    it is android.security.KeyStoreException &&
                    it.numericErrorCode == android.security.KeyStoreException.ERROR_KEY_DOES_NOT_EXIST)
            }
            if (!permanent) throw failure
            // A surviving certificate belonging to another pair is an integrity failure,
            // even if the private-key operation also reported permanent invalidation.
            store.getCertificate(id)?.publicKey?.let { key.verifyFingerprint(fingerprint(it)) }
            if (verifiedCandidateId != null) aliasesIncludingCandidate(store, verifiedCandidateId)
            requireDeviceSecurity()
            return WrappingKeyInspection.PermanentlyUnusable
        }
        // Keep namespace/certificate queries outside the native key inspection catch. Errors
        // from these queries cannot establish permanent loss of the private key.
        return inspectMissingPrivateKey(store, key, verifiedCandidateId)
    }

    private fun inspectMissingPrivateKey(
        store: KeyStore,
        key: WrappingKey.Generated,
        verifiedCandidateId: String?,
    ): WrappingKeyInspection {
        val certificate = store.getCertificate(key.id)
        val containsAlias = store.containsAlias(key.id)
        if (certificate != null) {
            key.verifyFingerprint(fingerprint(certificate.publicKey))
            // A matching certificate alone cannot distinguish transient private-key lookup
            // failure from a certificate-only entry. Require positive entry classification.
            if (Build.VERSION.SDK_INT !in 24..30 || !containsAlias ||
                !store.isCertificateEntry(key.id) || store.isKeyEntry(key.id)) throw VaultKeyUnavailableException()
        } else if (containsAlias) throw VaultKeyUnavailableException()

        requireDeviceSecurity()
        if (Build.VERSION.SDK_INT >= 31) return WrappingKeyInspection.PermanentlyUnusable

        val aliases = aliasesIncludingCandidate(store, verifiedCandidateId)
        if ((key.id in aliases) != containsAlias) throw VaultKeyUnavailableException()
        requireDeviceSecurity()
        // Legacy providers may return an empty list on a service failure. A new-password
        // save may create one candidate, then reopen Keystore and recheck this exact ID.
        return if (aliases.isEmpty() || (certificate != null && verifiedCandidateId == null)) {
            WrappingKeyInspection.RequiresLegacyReinspection
        } else WrappingKeyInspection.PermanentlyUnusable
    }

    private fun aliasesIncludingCandidate(store: KeyStore, candidateId: String?): Set<String> {
        val aliases = store.aliases().toList().toSet()
        if (candidateId != null && candidateId !in aliases) throw VaultKeyUnavailableException()
        return aliases
    }

    override suspend fun createVerified(id: String, policy: WrappingKeyPolicy): ByteArray {
        require(PasswordWrappingKeyId.isGenerated(id) && supportsPolicy(policy))
        val store = openStore()
        // The lifecycle supplies a fresh, unreferenced UUID for every attempt. Android's
        // generator can overwrite an alias, so refuse occupied aliases, including cert-only entries.
        if (store.getKey(id, null) != null || store.containsAlias(id) || store.getCertificate(id) != null) throw VaultKeyUnavailableException()
        val spec = KeyGenParameterSpec.Builder(id, KeyProperties.PURPOSE_DECRYPT)
            .setKeySize(2048).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_RSA_OAEP)
            .setDigests(KeyProperties.DIGEST_SHA256, KeyProperties.DIGEST_SHA1)
            .setUserAuthenticationRequired(true)
        if (Build.VERSION.SDK_INT >= 30) spec.setUserAuthenticationParameters(TIMED_AUTHENTICATION_SECONDS,
            KeyProperties.AUTH_BIOMETRIC_STRONG or KeyProperties.AUTH_DEVICE_CREDENTIAL)
        else spec.setUserAuthenticationValidityDurationSeconds(TIMED_AUTHENTICATION_SECONDS)
        val generated = KeyPairGenerator.getInstance("RSA", "AndroidKeyStore").apply { initialize(spec.build()) }.generateKeyPair()
        val privateKey = privateKey(store, id)
        authenticationPolicy(privateKey, id, policy)
        val public = publicKey(store, id, privateKey)
        if (!generated.public.encoded.contentEquals(public.encoded)) throw VaultKeyUnavailableException()
        requireUsablePrivateKey(privateKey)
        return fingerprint(public)
    }

    fun wrappingPair(key: WrappingKey): KeyPair {
        val store = openStore()
        val nativePrivate = privateKey(store, key.id)
        authenticationPolicy(nativePrivate, key.id, (key as? WrappingKey.Generated)?.policy)
        val public = publicKey(store, key.id, nativePrivate)
        if (key is WrappingKey.Generated) key.verifyFingerprint(fingerprint(public))
        requireUsablePrivateKey(nativePrivate)
        return KeyPair(public, nativePrivate)
    }

    fun unlockKey(key: WrappingKey): Pair<PrivateKey, KeyInfo> {
        val store = openStore()
        val nativePrivate = privateKey(store, key.id)
        val info = authenticationPolicy(nativePrivate, key.id, (key as? WrappingKey.Generated)?.policy)
        if (key is WrappingKey.Generated) key.verifyFingerprint(fingerprint(publicKey(store, key.id, nativePrivate)))
        return nativePrivate to info
    }

    private fun privateKey(store: KeyStore, id: String): PrivateKey =
        store.getKey(id, null) as? PrivateKey ?: throw VaultKeyUnavailableException()

    private fun publicKey(store: KeyStore, id: String, privateKey: PrivateKey): PublicKey {
        val encoded = store.getCertificate(id)?.publicKey?.encoded ?: throw VaultKeyUnavailableException()
        val public = KeyFactory.getInstance("RSA").generatePublic(X509EncodedKeySpec(encoded))
        if (privateKey !is RSAKey || public !is RSAKey || privateKey.modulus != public.modulus) throw VaultKeyUnavailableException()
        return public
    }

    private fun fingerprint(publicKey: PublicKey): ByteArray = MessageDigest.getInstance("SHA-256").digest(publicKey.encoded)

    private fun authenticationPolicy(key: PrivateKey, id: String, policy: WrappingKeyPolicy?): KeyInfo {
        if (key.algorithm != KeyProperties.KEY_ALGORITHM_RSA) throw VaultKeyUnavailableException()
        val info = KeyFactory.getInstance(key.algorithm, "AndroidKeyStore").getKeySpec(key, KeyInfo::class.java)
        // An unexpected unauthenticated key must never become an implicit quick-access mode.
        if (info.keystoreAlias != id || !info.isUserAuthenticationRequired || info.keySize != 2048 ||
            info.purposes and KeyProperties.PURPOSE_DECRYPT == 0) throw VaultKeyUnavailableException()
        // V1 may have either historical policy. Generated keys must be timed, but the creation
        // timeout remains provisional; validate the policy rather than an exact duration.
        if (policy != null && (!supportsPolicy(policy) ||
            info.userAuthenticationValidityDurationSeconds <= 0)) throw VaultKeyUnavailableException()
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
}
