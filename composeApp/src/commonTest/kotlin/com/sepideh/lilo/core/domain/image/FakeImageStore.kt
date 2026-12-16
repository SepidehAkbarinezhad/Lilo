package com.sepideh.lilo.core.domain.image

import com.sepideh.lilo.core.domain.images.ImageSource
import com.sepideh.lilo.core.domain.images.ImageStore

internal class FakeImageStore(initialImages: List<String> = emptyList()) : ImageStore {

    // Simulates the app's private image storage in memory.
    private val storedImages = initialImages.toMutableList()
    private var nextImageId = 1

    override suspend fun importImages(sources: List<ImageSource>): List<String> {
        val importedNames = sources.map {
            "${it.location.substringBeforeLast(".")}_${nextImageId++}.jpg"
        }
        storedImages.addAll(importedNames)

        return importedNames

    }

    override suspend fun removeImages(names: List<String>) {
        storedImages.removeAll(names)
    }

    fun getStoredImages(): List<String> = storedImages.toList()


}