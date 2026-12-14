package com.github.terrakok.wikwok.ui

import coil3.Image
import coil3.toBitmap
import coil3.request.ImageRequest

internal actual fun ImageRequest.Builder.softwareArtwork(): ImageRequest.Builder = this

internal actual fun artworkPixels(image: Image): IntArray? {
    val bitmap = image.toBitmap()
    if (bitmap.width <= 0 || bitmap.height <= 0) return null
    return IntArray(ARTWORK_GRID * ARTWORK_GRID) { i ->
        val x = ((i % ARTWORK_GRID + .5f) * bitmap.width / ARTWORK_GRID).toInt().coerceIn(0, bitmap.width - 1)
        val y = ((i / ARTWORK_GRID + .5f) * bitmap.height / ARTWORK_GRID).toInt().coerceIn(0, bitmap.height - 1)
        bitmap.getColor(x, y)
    }
}
