package com.sepideh.lilo.core.domain.images

/**
 * Represents the source of an image selected by the user
 * before importing it into the app's private storage.
 * The location is interpreted by the platform-specific implementation.
 */
data class ImageSource(val location: String)

/** Private image storage, independent of the feature that owns the attachment records. */
interface ImageStore {
    suspend fun importImages(sources: List<ImageSource>): List<String>
    suspend fun removeImages(names: List<String>)
}

const val IMAGE_SELECTION_LIMIT = 10

/** Stored names are relative file names, never user-supplied paths. */
fun requireImageName(name: String) {
    require(name.isNotBlank() && name != "." && name != ".." && '/' !in name && '\\' !in name)
}
