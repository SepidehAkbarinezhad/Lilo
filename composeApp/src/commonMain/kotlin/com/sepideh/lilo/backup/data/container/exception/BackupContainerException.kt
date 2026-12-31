package com.sepideh.lilo.backup.data.container.exception

/** Format errors are distinct from stream authentication failures and underlying I/O errors. */
internal sealed class BackupContainerException(message: String) : Exception(message) {
    class InvalidHeader : BackupContainerException("Invalid Lilo backup header")
    class UnsupportedFileFormat : BackupContainerException("Unsupported backup file format version")
    class UnsupportedEncryption : BackupContainerException("Unsupported backup encryption version")
    class UnsupportedFeature : BackupContainerException("Unsupported backup feature")
    class UnsupportedFeatureDataModel : BackupContainerException("Unsupported backup feature data model version")
    class InvalidPayload : BackupContainerException("Invalid backup entry sequence or length")
    class EntryTooLarge : BackupContainerException("Backup entry exceeds the supported size")
}
