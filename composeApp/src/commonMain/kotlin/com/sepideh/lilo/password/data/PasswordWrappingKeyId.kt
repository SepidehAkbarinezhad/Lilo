package com.sepideh.lilo.password.data

/**
 * RSA key identifiers used as Android Keystore aliases
 * and iOS private-key Keychain application tags. iOS public keys use
 * a derived ".public" tag; this does not change the pair's stored identity.
 *
 * Stored with each password record to identify which RSA key
 * was used to wrap its AES key when multiple RSA keys coexist.
 *
 * Existing identifiers must never change because stored
 * records depend on them for decryption.
 */
internal object PasswordWrappingKeyId {
    // Historical Android V1 keys are timed on older Android versions and may be
    // per-operation on Android 11+. OS upgrades retain the key's original policy.
    const val ANDROID_RSA_V1 = "lilo.passwords.reader.rsa.v1"
    // V2 requires timed authentication. Its initial 30-second window is provisional;
    // authentication must follow the actual KeyInfo policy, not the current OS.
    const val ANDROID_RSA_V2 = "lilo.passwords.reader.rsa.v2"
    // Software RSA-2048: WhenPasscodeSetThisDeviceOnly + userPresence protects
    // private-key retrieval. Keep existing keys and their ACLs unchanged. Public
    // items use the same accessibility without userPresence or synchronization.
    const val IOS_RSA_V1 = "com.sepideh.lilo.passwords.reader.rsa.v1"
}
