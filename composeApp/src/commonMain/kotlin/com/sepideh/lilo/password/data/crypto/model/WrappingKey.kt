package com.sepideh.lilo.password.data.crypto.model

import com.sepideh.lilo.password.data.PasswordWrappingKeyId
import com.sepideh.lilo.password.domain.crypto.VaultKeyUnavailableException

/** These codes are stored in the key catalog independently of the native key identity. */
internal enum class WrappingKeyPolicy(val code: Int) {
    ANDROID_TIMED(1),
    IOS_USER_PRESENCE(2),
}

internal sealed interface WrappingKey {
    val id: String

    enum class Historical(override val id: String) : WrappingKey {
        ANDROID_V1(PasswordWrappingKeyId.ANDROID_RSA_V1),
        IOS_V1(PasswordWrappingKeyId.IOS_RSA_V1),
    }

    class Generated(
        override val id: String,
        val policy: WrappingKeyPolicy,
        publicKeySha256: ByteArray,
    ) : WrappingKey {
        private val fingerprint = publicKeySha256.copyOf()

        /** Check the public half of the native pair actually used for the operation. */
        fun verifyFingerprint(observed: ByteArray) {
            if (!fingerprint.contentEquals(observed)) throw VaultKeyUnavailableException()
        }
    }
}

/** Only the narrowly identified legacy lookup can be retried with a verified candidate. */
internal sealed interface WrappingKeyInspection {
    class Usable(val publicKeySha256: ByteArray) : WrappingKeyInspection
    data object RequiresLegacyReinspection : WrappingKeyInspection
    // A surviving iOS private key can restore the public item on authenticated access.
    data object MissingPublicItem : WrappingKeyInspection
    data object PermanentlyUnusable : WrappingKeyInspection
}
