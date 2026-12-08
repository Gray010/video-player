package com.gray.player.player

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import android.view.SurfaceView
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.text.CueGroup
import com.gray.player.Settings
import java.util.Locale
import androidx.media3.common.VideoSize
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.mediacodec.MediaCodecDecoderException
import androidx.media3.exoplayer.mediacodec.MediaCodecRenderer
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

class Media3Engine(
    private val context: Context,
    private val uri: Uri,
    override val decoder: Decoder,
    startMs: Long,
    avoid: Set<String>,
) : Engine {
    override val kind = EngineKind.MEDIA3
    private val _state = MutableStateFlow(EngineState())
    override val state: StateFlow<EngineState> = _state.asStateFlow()

    private val meter = StutterMeter()

    // Declared before init: init builds the media item from it.
    private val external = mutableListOf<MediaItem.SubtitleConfiguration>()
    private val player: ExoPlayer = ExoPlayer.Builder(context, renderers(context, decoder, avoid + AutoPicker.knownBadDecoders))
        .setAudioAttributes(
            AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(),
            true,
        )
        .setHandleAudioBecomingNoisy(true)
        .build()

    init {
        player.addListener(object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) {
                _state.update {
                    it.copy(
                        playing = player.isPlaying,
                        buffering = player.playbackState == Player.STATE_BUFFERING,
                        ended = player.playbackState == Player.STATE_ENDED,
                        durationMs = player.duration.takeIf { d -> d != C.TIME_UNSET } ?: it.durationMs,
                    )
                }
            }

            override fun onVideoSizeChanged(videoSize: VideoSize) {
                _state.update { it.copy(videoWidth = videoSize.width, videoHeight = videoSize.height) }
            }

            override fun onPlayerError(error: PlaybackException) {
                val codec = (error.cause as? MediaCodecDecoderException)?.codecInfo?.name
                    ?: (error.cause as? MediaCodecRenderer.DecoderInitializationException)?.codecInfo?.name
                _state.update { it.copy(error = error.errorCodeName, failedDecoder = codec) }
            }

            // Media3 plays a file even when it has no decoder for one of its tracks (picture or sound
            // just goes missing). Treat that as a failure so Auto can switch engines.
            override fun onCues(cueGroup: CueGroup) {
                _state.update { it.copy(cue = cueGroup.cues.mapNotNull { c -> c.text?.toString() }.joinToString("\n").ifBlank { null }) }
            }

            override fun onTracksChanged(tracks: Tracks) {
                val text = tracks.groups.withIndex().filter { it.value.type == C.TRACK_TYPE_TEXT }
                val subs = text.flatMap { (g, group) ->
                    (0 until group.length).map { t ->
                        val f = group.getTrackFormat(t)
                        SubTrack("$g:$t", f.label ?: f.language?.let { Locale.forLanguageTag(it).displayLanguage } ?: "Track ${g + 1}")
                    }
                }
                val on = text.firstNotNullOfOrNull { (g, group) -> (0 until group.length).firstOrNull { group.isTrackSelected(it) }?.let { "$g:$it" } }
                _state.update { it.copy(subtitles = subs, subtitle = on) }
                val missing = listOf(C.TRACK_TYPE_VIDEO to "video", C.TRACK_TYPE_AUDIO to "audio")
                    .firstOrNull { (type, _) ->
                        tracks.containsType(type) && !tracks.isTypeSupported(type, false)
                    }
                if (missing != null) _state.update { it.copy(error = "Unsupported ${missing.second} codec") }
            }
        })
        player.addAnalyticsListener(object : AnalyticsListener {
            override fun onDroppedVideoFrames(eventTime: AnalyticsListener.EventTime, droppedFrames: Int, elapsedMs: Long) {
                if (meter.add(droppedFrames, SystemClock.elapsedRealtime())) _state.update { it.copy(stutter = true) }
            }
        })
        // Show subtitles in the phone's language by default, and untagged ones too.
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setPreferredTextLanguage(Locale.getDefault().language)
            .setSelectUndeterminedTextLanguage(true)
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, !Settings.subtitlesOn.value)
            .build()
        player.setMediaItem(item(), startMs)
        player.prepare()
        player.playWhenReady = true
    }

    override val positionMs: Long get() = player.currentPosition

    override fun attach(view: SurfaceView) = player.setVideoSurfaceView(view)
    override fun play() = player.play()
    override fun pause() = player.pause()

    override fun seekTo(ms: Long, exact: Boolean) {
        player.setSeekParameters(if (exact) SeekParameters.EXACT else SeekParameters.CLOSEST_SYNC)
        player.seekTo(ms)
        meter.reset() // seeking drops frames by design
    }

    override fun setSpeed(speed: Float) = player.setPlaybackSpeed(speed)
    override fun setMuted(muted: Boolean) { player.volume = if (muted) 0f else 1f }
    override fun release() = player.release()

    private fun item() = MediaItem.Builder().setUri(uri).setSubtitleConfigurations(external).build()

    override fun selectSubtitle(id: String?) {
        val builder = player.trackSelectionParameters.buildUpon().clearOverridesOfType(C.TRACK_TYPE_TEXT)
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, id == null)
        if (id != null) {
            val (g, t) = id.split(':').map(String::toInt)
            builder.setOverrideForType(TrackSelectionOverride(player.currentTracks.groups[g].mediaTrackGroup, t))
        }
        player.trackSelectionParameters = builder.build()
    }

    override fun addSubtitle(uri: Uri) {
        val name = displayName(context, uri).lowercase()
        val mime = when {
            name.endsWith(".vtt") -> MimeTypes.TEXT_VTT
            name.endsWith(".ass") || name.endsWith(".ssa") -> MimeTypes.TEXT_SSA
            name.endsWith(".ttml") || name.endsWith(".xml") -> MimeTypes.APPLICATION_TTML
            else -> MimeTypes.APPLICATION_SUBRIP
        }
        external += MediaItem.SubtitleConfiguration.Builder(uri).setMimeType(mime).setLabel(name.substringBeforeLast('.'))
            .setSelectionFlags(C.SELECTION_FLAG_DEFAULT).build()
        val at = player.currentPosition
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .clearOverridesOfType(C.TRACK_TYPE_TEXT).setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false).build()
        player.setMediaItem(item(), at)
        player.prepare()
    }

    private companion object {
        fun renderers(context: Context, decoder: Decoder, avoid: Set<String>) = DefaultRenderersFactory(context)
            .setEnableDecoderFallback(true)
            .setMediaCodecSelector { mime, secure, tunneling ->
                val all = MediaCodecSelector.DEFAULT.getDecoderInfos(mime, secure, tunneling).filter { it.name !in avoid }
                if (!MimeTypes.isVideo(mime)) return@setMediaCodecSelector all
                when (decoder) {
                    Decoder.HARDWARE -> all.filter { it.hardwareAccelerated }
                    Decoder.SOFTWARE -> all.filter { it.softwareOnly }
                    // Hardware first, then the phone's software decoders if hardware fails.
                    Decoder.HARDWARE_COMPATIBLE -> all.sortedBy { !it.hardwareAccelerated }
                }
            }
    }
}
