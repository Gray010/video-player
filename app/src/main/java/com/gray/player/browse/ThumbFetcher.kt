package com.gray.player.browse

import android.net.Uri
import android.util.Size
import coil3.ImageLoader
import coil3.asImage
import coil3.decode.DataSource
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.fetch.ImageFetchResult
import coil3.request.Options
import coil3.size.pxOrElse

/** A MediaStore video whose thumbnail we want. */
data class Thumb(val uri: Uri)

/**
 * Uses the system thumbnail cache (ContentResolver.loadThumbnail) instead of decoding frames
 * ourselves: it is near-instant after the first view and costs no battery on scroll.
 */
class ThumbFetcher(private val data: Thumb, private val options: Options) : Fetcher {
    override suspend fun fetch(): FetchResult {
        val w = options.size.width.pxOrElse { 512 }.coerceIn(96, 1280)
        val h = options.size.height.pxOrElse { w * 9 / 16 }.coerceIn(54, 1280)
        val bitmap = options.context.contentResolver.loadThumbnail(data.uri, Size(w, h), null)
        return ImageFetchResult(bitmap.asImage(), isSampled = true, dataSource = DataSource.DISK)
    }

    class Factory : Fetcher.Factory<Thumb> {
        override fun create(data: Thumb, options: Options, imageLoader: ImageLoader): Fetcher =
            ThumbFetcher(data, options)
    }

    class Keyer : coil3.key.Keyer<Thumb> {
        override fun key(data: Thumb, options: Options): String = "thumb:${data.uri}"
    }
}
