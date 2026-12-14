package com.github.terrakok.wikwok.ui

import android.graphics.Bitmap
import coil3.Image
import coil3.toBitmap
import coil3.request.ImageRequest
import coil3.request.allowHardware

internal actual fun ImageRequest.Builder.softwareArtwork(): ImageRequest.Builder = allowHardware(false)

internal actual fun artworkPixels(image: Image): IntArray? {
    val bitmap = image.toBitmap()
    val sample = Bitmap.createScaledBitmap(bitmap, ARTWORK_GRID, ARTWORK_GRID, true)
    return IntArray(ARTWORK_GRID * ARTWORK_GRID).also {
        sample.getPixels(it, 0, ARTWORK_GRID, 0, 0, ARTWORK_GRID, ARTWORK_GRID)
    }
}
