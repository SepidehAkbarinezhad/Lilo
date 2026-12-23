package com.sepideh.lilo.password.data

import com.sepideh.lilo.password.data.crypto.PlatformWrappingKeys
import com.sepideh.lilo.password.data.crypto.model.WrappingKey
import com.sepideh.lilo.password.data.crypto.model.WrappingKeyInspection
import com.sepideh.lilo.password.data.crypto.model.WrappingKeyPolicy
import com.sepideh.lilo.password.domain.crypto.DeviceLockRequiredException
import com.sepideh.lilo.password.domain.crypto.VaultKeyUnavailableException
import kotlinx.cinterop.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import platform.CoreFoundation.*
import platform.Foundation.*
import platform.LocalAuthentication.*
import platform.Security.*
import platform.CoreCrypto.CC_SHA256
import platform.UIKit.UIApplication

@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
internal class IosRecordKeys : PlatformWrappingKeys {
    override val creationPolicy = WrappingKeyPolicy.IOS_USER_PRESENCE
    override val historicalKey = WrappingKey.Historical.IOS_V1
    override fun supportsPolicy(policy: WrappingKeyPolicy) = policy == WrappingKeyPolicy.IOS_USER_PRESENCE

    // Serialize creation and public-item migration, never the authentication prompt.
    private val writes = Mutex()

    private fun query(wrappingKeyId: String, public: Boolean): Map<Any?, Any?> {
        IosPasswordCipher.validateWrappingKeyId(wrappingKeyId)
        // Keep the historical private tag. A separate public tag also avoids matching
        // private-key queries in older binaries that did not specify the key class.
        val tag = if (public) "$wrappingKeyId.public" else wrappingKeyId
        return mapOf(cfObject(kSecClass) to cfObject(kSecClassKey),
            cfObject(kSecAttrApplicationTag) to tag.encodeToByteArray().asData(),
            cfObject(kSecAttrKeyType) to cfObject(kSecAttrKeyTypeRSA),
            cfObject(kSecAttrKeyClass) to cfObject(if (public) kSecAttrKeyClassPublic else kSecAttrKeyClassPrivate),
            cfObject(kSecAttrSynchronizable) to false)
    }

    private suspend fun requireProtectedKeychain() {
        val available = withContext(Dispatchers.Main.immediate) { UIApplication.sharedApplication.protectedDataAvailable }
        if (!available) throw VaultKeyUnavailableException()
        val context = LAContext()
        try {
            memScoped {
                val error = alloc<ObjCObjectVar<NSError?>>()
                error.value = null
                if (!context.canEvaluatePolicy(LAPolicyDeviceOwnerAuthentication, error.ptr)) {
                    if (error.value?.domain == LAErrorDomain && error.value?.code == LAErrorPasscodeNotSet) {
                        throw DeviceLockRequiredException()
                    }
                    throw VaultKeyUnavailableException()
                }
            }
        } finally { context.invalidate() }
    }

    override suspend fun inspectForWriting(key: WrappingKey.Generated, verifiedCandidateId: String?): WrappingKeyInspection =
        writes.withLock {
            requireProtectedKeychain()
            val stored = copyPublicKey(key.id)
            try {
                if (!privateKeyExists(key.id)) {
                    if (stored != null) key.verifyFingerprint(fingerprint(stored))
                    else requireUnusedTag("${key.id}.public")
                    requireUnusedTag(key.id)
                    requireProtectedKeychain()
                    WrappingKeyInspection.PermanentlyUnusable
                } else if (stored == null) {
                    requireUnusedTag("${key.id}.public")
                    // A UI-denied lookup alone cannot establish that the expected private item survived.
                    if (privateLabel(key.id) == null) throw VaultKeyUnavailableException()
                    requirePrivateAuthentication(key.id)
                    requireProtectedKeychain()
                    WrappingKeyInspection.MissingPublicItem
                } else {
                    verifyGeneratedPrivateKey(stored, key.id)
                    WrappingKeyInspection.Usable(fingerprint(stored))
                }
            } finally { stored?.let { CFRelease(it) } }
        }

    override suspend fun createVerified(id: String, policy: WrappingKeyPolicy): ByteArray = writes.withLock {
        if (!PasswordWrappingKeyId.isGenerated(id) || !supportsPolicy(policy)) throw VaultKeyUnavailableException()
        requireProtectedKeychain()
        // Keychain can outlive the catalog. A leftover half or an ambiguous lookup reserves the tag.
        requireUnusedTag(id)
        requireUnusedTag("$id.public")
        currentCoroutineContext().ensureActive()
        val publicKey = createKeyPair(id)
        try {
            verifyGeneratedPrivateKey(publicKey, id)
            fingerprint(publicKey)
        } finally { CFRelease(publicKey) }
    }

    private fun requireUnusedTag(tag: String) {
        val status = withDictionary(mapOf(cfObject(kSecClass) to cfObject(kSecClassKey),
            cfObject(kSecAttrApplicationTag) to tag.encodeToByteArray().asData(),
            cfObject(kSecAttrSynchronizable) to cfObject(kSecAttrSynchronizableAny),
            cfObject(kSecUseAuthenticationUI) to cfObject(kSecUseAuthenticationUIFail))) { SecItemCopyMatching(it, null) }
        if (status != errSecItemNotFound) throw VaultKeyUnavailableException()
    }

    private fun generatedPublicKey(key: WrappingKey.Generated): SecKeyRef {
        val stored = copyPublicKey(key.id) ?: throw VaultKeyUnavailableException()
        try {
            key.verifyFingerprint(fingerprint(stored))
            verifyGeneratedPrivateKey(stored, key.id)
            return stored
        } catch (failure: Throwable) {
            CFRelease(stored)
            throw failure
        }
    }

    suspend fun wrap(key: ByteArray, wrappingKey: WrappingKey): ByteArray {
        require(key.size == 64)
        return writes.withLock {
            requireProtectedKeychain()
            val publicKey = when (wrappingKey) {
                is WrappingKey.Generated -> generatedPublicKey(wrappingKey)
                historicalKey -> legacyPublicKeyForWrapping()
                else -> throw VaultKeyUnavailableException()
            }
            try { withData(key) { input ->
                val encrypted = SecKeyCreateEncryptedData(publicKey, kSecKeyAlgorithmRSAEncryptionOAEPSHA256, input, null)
                    ?: throw VaultKeyUnavailableException()
                (CFBridgingRelease(encrypted) as NSData).asBytes()
            } } finally { CFRelease(publicKey) }
        }
    }

    // Called with writes held. Existing records can never create a replacement pair.
    private suspend fun legacyPublicKeyForWrapping(): SecKeyRef {
        val wrappingKeyId = historicalKey.id
        val privateExists = privateKeyExists(wrappingKeyId)
        val stored = copyPublicKey(wrappingKeyId)
        if (stored != null) {
            try {
                if (!privateExists) throw VaultKeyUnavailableException()
                // Public items come from verified imports or generation of their pair.
                // The private item must also exist; recheck identity when metadata is
                // available without introducing a new prompt.
                if (verifyPrivateLabel(stored, wrappingKeyId)) removeVerifiedLegacyFile(stored)
                return stored
            } catch (failure: Throwable) { CFRelease(stored); throw failure }
        }
        val legacy = readLegacyPublicKey()
        if (legacy != null) {
            try {
                if (!privateExists || !verifyPrivateLabel(legacy, wrappingKeyId)) throw VaultKeyUnavailableException()
                storeVerifiedPublicKey(legacy, wrappingKeyId)
                removeVerifiedLegacyFile(legacy)
                return legacy
            } catch (failure: Throwable) { CFRelease(legacy); throw failure }
        }
        throw VaultKeyUnavailableException()
    }

    private fun privateKeyExists(wrappingKeyId: String): Boolean {
        val status = withDictionary(query(wrappingKeyId, public = false) +
            (cfObject(kSecUseAuthenticationUI) to cfObject(kSecUseAuthenticationUIFail))) { SecItemCopyMatching(it, null) }
        return when (status) {
            errSecSuccess, errSecInteractionNotAllowed -> true
            errSecItemNotFound -> false
            else -> throw VaultKeyUnavailableException()
        }
    }

    private fun verifyGeneratedPrivateKey(publicKey: SecKeyRef, id: String) {
        if (!verifyPrivateLabel(publicKey, id)) throw VaultKeyUnavailableException()
        requirePrivateAuthentication(id)
    }

    // Software RSA protects retrieval of the private reference itself. Verify the
    // user-presence barrier independently of the prompt-free metadata lookup.
    private fun requirePrivateAuthentication(id: String) = memScoped {
        val result = alloc<CFTypeRefVar>()
        result.value = null
        val status = withDictionary(query(id, public = false) + mapOf(
            cfObject(kSecReturnRef) to true,
            cfObject(kSecUseAuthenticationUI) to cfObject(kSecUseAuthenticationUIFail))) { SecItemCopyMatching(it, result.ptr) }
        result.value?.let { CFRelease(it) }
        if (status != errSecInteractionNotAllowed) throw VaultKeyUnavailableException()
    }

    private fun verifyPrivateLabel(publicKey: SecKeyRef, wrappingKeyId: String): Boolean {
        val privateLabel = privateLabel(wrappingKeyId) ?: return false
        val publicAttributes = CFBridgingRelease(SecKeyCopyAttributes(publicKey)) as? Map<*, *>
        val publicLabel = publicAttributes?.get(cfObject(kSecAttrApplicationLabel)) as? NSData ?: return false
        if (!privateLabel.isEqualToData(publicLabel)) throw VaultKeyUnavailableException()
        return true
    }

    // Null means metadata is unavailable without authentication. Require a single match
    // for the exact tag, RSA private-key class and (for generated keys) accessibility.
    private fun privateLabel(wrappingKeyId: String): NSData? = memScoped {
        val result = alloc<CFTypeRefVar>(); result.value = null
        val status = withDictionary(query(wrappingKeyId, public = false) + mapOf(
            cfObject(kSecReturnAttributes) to true, cfObject(kSecMatchLimit) to cfObject(kSecMatchLimitAll),
            cfObject(kSecUseAuthenticationUI) to cfObject(kSecUseAuthenticationUIFail))) { SecItemCopyMatching(it, result.ptr) }
        val matches = CFBridgingRelease(result.value) as? List<*>
        if (status == errSecInteractionNotAllowed) return@memScoped null
        if (status != errSecSuccess) throw VaultKeyUnavailableException()
        val attributes = matches?.singleOrNull() as? Map<*, *> ?: throw VaultKeyUnavailableException()
        if (wrappingKeyId != historicalKey.id &&
            attributes[cfObject(kSecAttrAccessible)] != cfObject(kSecAttrAccessibleWhenPasscodeSetThisDeviceOnly)) {
            throw VaultKeyUnavailableException()
        }
        val privateLabel = attributes[cfObject(kSecAttrApplicationLabel)] as? NSData ?: return@memScoped null
        if (privateLabel.length == 0uL) throw VaultKeyUnavailableException()
        privateLabel
    }

    private fun copyPublicKey(wrappingKeyId: String): SecKeyRef? = memScoped {
        val result = alloc<CFTypeRefVar>(); result.value = null
        val status = withDictionary(query(wrappingKeyId, public = true) + mapOf(
            cfObject(kSecReturnAttributes) to true, cfObject(kSecReturnRef) to true,
            cfObject(kSecMatchLimit) to cfObject(kSecMatchLimitAll),
            cfObject(kSecUseAuthenticationUI) to cfObject(kSecUseAuthenticationUIFail))) { SecItemCopyMatching(it, result.ptr) }
        val matches = CFBridgingRelease(result.value) as? List<*>
        if (status == errSecItemNotFound) return@memScoped null
        if (status != errSecSuccess) throw VaultKeyUnavailableException()
        val attributes = matches?.singleOrNull() as? Map<*, *> ?: throw VaultKeyUnavailableException()
        if (attributes[cfObject(kSecAttrAccessible)] != cfObject(kSecAttrAccessibleWhenPasscodeSetThisDeviceOnly)) {
            throw VaultKeyUnavailableException()
        }
        val key: SecKeyRef = (CFBridgingRetain(attributes[cfObject(kSecValueRef)]) ?: throw VaultKeyUnavailableException()).reinterpret()
        try { validatePublicKey(key); key }
        catch (failure: Throwable) { CFRelease(key); throw failure }
    }

    // Import only public keys matched by private-key metadata or derived from the
    // authenticated private reference. A duplicate still requires exact read-back.
    private fun storeVerifiedPublicKey(publicKey: SecKeyRef, wrappingKeyId: String) {
        validatePublicKey(publicKey)
        val status = withDictionary(query(wrappingKeyId, public = true) + mapOf(
            cfObject(kSecValueRef) to cfObject(publicKey),
            cfObject(kSecAttrAccessible) to cfObject(kSecAttrAccessibleWhenPasscodeSetThisDeviceOnly))) { SecItemAdd(it, null) }
        if (status != errSecSuccess && status != errSecDuplicateItem) throw VaultKeyUnavailableException()
        verifyStoredPublicKey(publicKey, wrappingKeyId)
    }

    private fun verifyStoredPublicKey(publicKey: SecKeyRef, wrappingKeyId: String) {
        val stored = copyPublicKey(wrappingKeyId) ?: throw VaultKeyUnavailableException()
        try {
            if (!publicData(stored).isEqualToData(publicData(publicKey))) throw VaultKeyUnavailableException()
        } finally { CFRelease(stored) }
    }

    private fun createKeyPair(wrappingKeyId: String): SecKeyRef {
        // Software RSA userPresence guards Keychain retrieval. Do not change the
        // existing private policy or use Secure Enclave's privateKeyUsage flag.
        val control = SecAccessControlCreateWithFlags(kCFAllocatorDefault,
            kSecAttrAccessibleWhenPasscodeSetThisDeviceOnly, kSecAccessControlUserPresence, null)
            ?: throw VaultKeyUnavailableException()
        try {
            val privateAttributes = mapOf(cfObject(kSecAttrApplicationTag) to wrappingKeyId.encodeToByteArray().asData(),
                cfObject(kSecAttrIsPermanent) to true, cfObject(kSecAttrSynchronizable) to false,
                cfObject(kSecAttrAccessControl) to cfObject(control))
            val publicAttributes = mapOf(cfObject(kSecAttrApplicationTag) to "$wrappingKeyId.public".encodeToByteArray().asData(),
                cfObject(kSecAttrIsPermanent) to true, cfObject(kSecAttrSynchronizable) to false,
                cfObject(kSecAttrAccessible) to cfObject(kSecAttrAccessibleWhenPasscodeSetThisDeviceOnly))
            // Both items are requested together, but persistence is not atomic. Leave
            // partial state intact on failure; the creation guards prevent regeneration.
            val privateKey = memScoped {
                val error = alloc<CFErrorRefVar>(); error.value = null
                try {
                    withDictionary(mapOf(cfObject(kSecAttrKeyType) to cfObject(kSecAttrKeyTypeRSA),
                        cfObject(kSecAttrKeySizeInBits) to 2048, cfObject(kSecPrivateKeyAttrs) to privateAttributes,
                        cfObject(kSecPublicKeyAttrs) to publicAttributes)) { SecKeyCreateRandomKey(it, error.ptr) }
                        ?: run {
                            val code = error.value?.let { CFErrorGetCode(it) }
                            NSLog("LiloPasswordAuth: key generation failed, code=$code")
                            throw VaultKeyUnavailableException()
                        }
                } finally { error.value?.let { CFRelease(it) } }
            }
            try {
                val publicKey = SecKeyCopyPublicKey(privateKey) ?: throw VaultKeyUnavailableException()
                try { verifyStoredPublicKey(publicKey, wrappingKeyId); return publicKey }
                catch (failure: Throwable) { CFRelease(publicKey); throw failure }
            } finally { CFRelease(privateKey) }
        } finally { CFRelease(control) }
    }

    suspend fun unwrap(wrapped: ByteArray, wrappingKey: WrappingKey, context: LAContext, reason: String): ByteArray? {
        val wrappingKeyId = wrappingKey.id
        require(wrapped.size == 256)
        if (wrappingKey is WrappingKey.Generated) requirePrivateAuthentication(wrappingKeyId)
        val privateKey: SecKeyRef = memScoped {
            val result = alloc<CFTypeRefVar>(); result.value = null
            context.localizedReason = reason
            val status = withDictionary(query(wrappingKeyId, public = false) + mapOf(cfObject(kSecReturnRef) to true,
                cfObject(kSecUseAuthenticationContext) to context)) { SecItemCopyMatching(it, result.ptr) }
            if (status != errSecSuccess) {
                result.value?.let { CFRelease(it) }
                if (status == errSecUserCanceled) return null
                if (status == errSecItemNotFound) throw VaultKeyUnavailableException()
                NSLog("LiloPasswordAuth: key lookup failed, OSStatus=$status")
                error("Authentication failed")
            }
            requireNotNull(result.value).reinterpret()
        }
        var key: ByteArray? = null
        var derived: SecKeyRef? = null
        try {
            derived = SecKeyCopyPublicKey(privateKey)
            if (wrappingKey is WrappingKey.Generated) {
                wrappingKey.verifyFingerprint(fingerprint(derived ?: throw VaultKeyUnavailableException()))
            }
            key = decrypt(privateKey, wrapped) ?: return null
            require(key.size == 64)
            try {
                writes.withLock {
                    currentCoroutineContext().ensureActive()
                    if (derived != null) maintainPublicKey(derived, wrappingKeyId)
                }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) {
                // Optional public-key maintenance must not break a valid unlock.
                // Leave both the private key and legacy file available for retry.
            }
            currentCoroutineContext().ensureActive()
            return key.also { key = null }
        } finally { key?.fill(0); derived?.let { CFRelease(it) }; CFRelease(privateKey) }
    }

    // Use the ordinary authenticated operation to repair a missing public item. The
    // caller has already checked a generated key against its catalog fingerprint.
    private suspend fun maintainPublicKey(publicKey: SecKeyRef, wrappingKeyId: String) {
        validatePublicKey(publicKey)
        currentCoroutineContext().ensureActive()
        // Check before adding: Keychain uniqueness also includes the key's public
        // hash, so a conflicting key with the same tag is not necessarily duplicate.
        val stored = copyPublicKey(wrappingKeyId)
        if (stored != null) {
            try { if (!publicData(stored).isEqualToData(publicData(publicKey))) throw VaultKeyUnavailableException() }
            finally { CFRelease(stored) }
        } else storeVerifiedPublicKey(publicKey, wrappingKeyId)
        if (wrappingKeyId == historicalKey.id) removeVerifiedLegacyFile(publicKey)
    }

    private fun decrypt(privateKey: SecKeyRef, wrapped: ByteArray): ByteArray? = withData(wrapped) { input -> memScoped {
        val error = alloc<CFErrorRefVar>(); error.value = null
        val decrypted = SecKeyCreateDecryptedData(privateKey, kSecKeyAlgorithmRSAEncryptionOAEPSHA256, input, error.ptr)
        try {
            if (decrypted == null) {
                val code = error.value?.let { CFErrorGetCode(it) }
                if (code == errSecUserCanceled.toLong() || code == -2L) null
                else {
                    NSLog("LiloPasswordAuth: key unwrap failed, code=$code")
                    error("Authentication failed")
                }
            } else (CFBridgingRelease(decrypted) as NSData).asBytes()
        } finally { error.value?.let { CFRelease(it) } }
    } }

    private fun readLegacyPublicKey(): SecKeyRef? = memScoped {
        val path = passwordDirectory() + "/reader-public.der"
        val manager = NSFileManager.defaultManager
        val error = alloc<ObjCObjectVar<NSError?>>(); error.value = null
        val attributes = manager.attributesOfItemAtPath(path, error.ptr)
        if (attributes == null) {
            val failure = error.value
            if (failure != null && failure.domain == NSCocoaErrorDomain &&
                failure.code in listOf(NSFileReadNoSuchFileError, NSFileNoSuchFileError)) return@memScoped null
            throw VaultKeyUnavailableException()
        }
        val size = (attributes[NSFileSize] as? NSNumber)?.unsignedLongLongValue ?: throw VaultKeyUnavailableException()
        if (size !in 1uL..1024uL) throw VaultKeyUnavailableException()
        val data = manager.contentsAtPath(path) ?: throw VaultKeyUnavailableException()
        val key = withData(data.asBytes()) { bytes -> withDictionary(mapOf(
            cfObject(kSecAttrKeyType) to cfObject(kSecAttrKeyTypeRSA),
            cfObject(kSecAttrKeyClass) to cfObject(kSecAttrKeyClassPublic))) { SecKeyCreateWithData(bytes, it, null) } }
            ?: throw VaultKeyUnavailableException()
        try { validatePublicKey(key); key }
        catch (failure: Throwable) { CFRelease(key); throw failure }
    }

    private suspend fun removeVerifiedLegacyFile(publicKey: SecKeyRef) {
        try {
            val legacy = readLegacyPublicKey() ?: return
            try {
                if (!publicData(legacy).isEqualToData(publicData(publicKey))) return
                currentCoroutineContext().ensureActive()
                // A failed removal is harmless and retried. Never remove an unreadable
                // or different legacy key, or delete before Keychain read-back succeeds.
                NSFileManager.defaultManager.removeItemAtPath(passwordDirectory() + "/reader-public.der", null)
            } finally { CFRelease(legacy) }
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { /* Retain the legacy file for a later retry. */ }
    }

    private fun validatePublicKey(key: SecKeyRef) {
        if (SecKeyGetBlockSize(key) != 256uL || !SecKeyIsAlgorithmSupported(key, kSecKeyOperationTypeEncrypt,
                kSecKeyAlgorithmRSAEncryptionOAEPSHA256)) throw VaultKeyUnavailableException()
    }
    private fun fingerprint(key: SecKeyRef): ByteArray {
        val data = publicData(key)
        if (data.length == 0uL || data.length > 1024uL) throw VaultKeyUnavailableException()
        return ByteArray(32).also { hash ->
            hash.usePinned { CC_SHA256(data.bytes, data.length.toUInt(), it.addressOf(0).reinterpret()) }
        }
    }

    private fun publicData(key: SecKeyRef): NSData =
        CFBridgingRelease(SecKeyCopyExternalRepresentation(key, null)) as? NSData ?: throw VaultKeyUnavailableException()
    private fun ByteArray.asData(): NSData = usePinned { NSData.create(bytes = it.addressOf(0), length = size.toULong()) }
    private fun NSData.asBytes(): ByteArray = bytes!!.reinterpret<ByteVar>().readBytes(length.toInt())
    private fun <T> withData(bytes: ByteArray, block: (CFDataRef) -> T): T {
        val data: CFDataRef = requireNotNull(CFBridgingRetain(bytes.asData())).reinterpret()
        return try { block(data) } finally { CFRelease(data) }
    }
}
