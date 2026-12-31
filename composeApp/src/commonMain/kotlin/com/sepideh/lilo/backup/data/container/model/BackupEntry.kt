package com.sepideh.lilo.backup.data.container.model

/** One opaque record or binary chunk. The codec clears [body] after use. */
internal class BackupEntry(val type: Int, val body: ByteArray) {
    companion object {
        // Identifies the final entry containing backup summary information.
        const val SUMMARY = 0xff
    }
}
