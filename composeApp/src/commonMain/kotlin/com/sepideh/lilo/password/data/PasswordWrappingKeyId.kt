package com.sepideh.lilo.password.data

/**
 * RSA key identifiers used as Android Keystore aliases
 * and iOS Keychain application tags.
 *
 * Stored with each password record to identify which RSA key
 * was used to wrap its AES key when multiple RSA keys coexist.
 *
 * Existing identifiers must never change because stored
 * records depend on them for decryption.
 */
internal object PasswordWrappingKeyId {
    const val ANDROID_RSA_V1 = "lilo.passwords.reader.rsa.v1"
    const val ANDROID_RSA_V2 = "lilo.passwords.reader.rsa.v2"
    const val IOS_RSA_V1 = "com.sepideh.lilo.passwords.reader.rsa.v1"
}
