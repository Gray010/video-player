package com.gray.player.player

import android.content.Context
import android.media.MediaCodecList
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri

/** What is inside a file, read from its headers before playback starts. */
data class Probe(val videoMime: String?, val audioMime: String?, val width: Int, val height: Int, val ext: String) {
    /** Groups files that should play the same way, e.g. "mkv|video/hevc|audio/vnd.dts". */
    val typeKey: String get() = listOf(ext, videoMime ?: "-", audioMime ?: "-").joinToString("|")
}

/** Auto's first guess for a file, plus a warning to show (e.g. 8K beyond the hardware). */
data class Pick(val kind: EngineKind, val decoder: Decoder, val warning: String? = null)

object AutoPicker {
    // Containers that Media3 cannot open; FFmpeg (mpv) can.
    private val mpvOnlyExtensions = setOf("wmv", "asf", "rm", "rmvb", "divx", "vob", "ogv", "f4v", "mts", "m2ts", "dv", "nut")

    // Decoders reported broken on common chips (glitches, green frames or hangs), skipped by Media3.
    // Ones that fail on this phone are learned at runtime and added via Store.badDecoders.
    val knownBadDecoders = setOf(
        "OMX.MTK.VIDEO.DECODER.MPEG4",
        "OMX.SEC.mp4.dec",
        "OMX.google.h263.decoder",
    )

    fun probe(context: Context, uri: Uri, name: String): Probe {
        val ext = name.substringAfterLast('.', "").lowercase()
        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(context, uri, null)
            var video: MediaFormat? = null
            var audio: String? = null
            for (i in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(i)
                val mime = format.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("video/") && video == null) video = format
                if (mime.startsWith("audio/") && audio == null) audio = mime
            }
            Probe(
                video?.getString(MediaFormat.KEY_MIME), audio,
                video?.getInteger(MediaFormat.KEY_WIDTH) ?: 0, video?.getInteger(MediaFormat.KEY_HEIGHT) ?: 0, ext,
            )
        } catch (_: Exception) {
            // The platform extractor can't read this container; decide by extension alone.
            Probe(null, null, 0, 0, ext)
        } finally {
            extractor.release()
        }
    }

    fun pick(probe: Probe, avoid: Set<String>): Pick {
        if (probe.videoMime == null && probe.audioMime == null) {
            return if (probe.ext in mpvOnlyExtensions) Pick(EngineKind.MPV, Decoder.HARDWARE_COMPATIBLE)
            else Pick(EngineKind.MEDIA3, Decoder.HARDWARE_COMPATIBLE)
        }
        if (probe.audioMime != null && !hasDecoder(probe.audioMime, 0, 0, hardware = false, avoid)) {
            // e.g. DTS or TrueHD: keep hardware video, let FFmpeg do the sound.
            return Pick(EngineKind.MPV, Decoder.HARDWARE_COMPATIBLE)
        }
        val mime = probe.videoMime ?: return Pick(EngineKind.MEDIA3, Decoder.HARDWARE_COMPATIBLE)
        if (hasDecoder(mime, probe.width, probe.height, hardware = true, avoid)) {
            return Pick(EngineKind.MEDIA3, Decoder.HARDWARE_COMPATIBLE)
        }
        val tooBig = maxOf(probe.width, probe.height) >= 3800 && hasDecoder(mime, 0, 0, hardware = true, avoid)
        // No usable hardware decoder: FFmpeg's threaded software decoder beats the phone's own software ones.
        return Pick(
            EngineKind.MPV,
            Decoder.SOFTWARE,
            warning = if (tooBig) "This phone's hardware can't decode ${probe.width}×${probe.height}; playing in software, it may stutter" else null,
        )
    }

    fun hasDecoder(mime: String, width: Int, height: Int, hardware: Boolean, avoid: Set<String>): Boolean =
        MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.any { info ->
            !info.isEncoder &&
                info.name !in avoid && info.name !in knownBadDecoders &&
                (!hardware || info.isHardwareAccelerated) &&
                info.supportedTypes.any { it.equals(mime, ignoreCase = true) } &&
                (width <= 0 || height <= 0 || runCatching {
                    info.getCapabilitiesForType(mime).videoCapabilities?.isSizeSupported(width, height) ?: true
                }.getOrDefault(true))
        }
}

/** Counts dropped frames over a sliding window; true once playback has visibly stuttered. */
class StutterMeter(private val windowMs: Long = 10_000, private val threshold: Int = 24) {
    private val drops = ArrayDeque<Pair<Long, Int>>()

    @Synchronized
    fun add(count: Int, nowMs: Long): Boolean {
        if (count <= 0) return false
        drops.addLast(nowMs to count)
        while (drops.isNotEmpty() && nowMs - drops.first().first > windowMs) drops.removeFirst()
        return drops.sumOf { it.second } >= threshold
    }

    @Synchronized
    fun reset() = drops.clear()
}
