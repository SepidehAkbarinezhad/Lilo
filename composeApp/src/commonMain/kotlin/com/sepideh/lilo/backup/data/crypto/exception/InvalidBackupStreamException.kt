package com.sepideh.lilo.backup.data.crypto.exception

/** Covers a wrong passphrase, a damaged frame and an incomplete stream alike. */
internal class InvalidBackupStreamException : Exception("Invalid encrypted backup stream")
