package com.sepideh.lilo.backup.data.crypto

import androidx.annotation.Keep

// JNI entry points use the original class and method names in minified builds.
@Keep
internal object AndroidSodium : BackupSodium {
    init {
        System.loadLibrary("lilo_sodium")
    }

    external override fun initialize(passphrase: ByteArray, header: ByteArray, encrypt: Boolean): ByteArray

    external override fun transform(
        state: ByteArray,
        input: ByteArray,
        size: Int,
        output: ByteArray,
        associatedData: ByteArray,
        encrypt: Boolean,
        final: Boolean,
    ): Boolean
}
