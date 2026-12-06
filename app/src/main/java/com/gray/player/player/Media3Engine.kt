package com.gray.player.player

import android.content.Context
import android.net.Uri
import android.view.SurfaceView
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

class Media3Engine(
    context: Context,
    uri: Uri,
    override val decoder: Decoder,
    startMs: Long,
) : Engine {
    override val kind = EngineKind.MEDIA3
    private val _state = MutableStateFlow(EngineState())
    override val state: StateFlow<EngineState> = _state.asStateFlow()

    private val player: ExoPlayer = ExoPlayer.Builder(context, renderers(context, decoder))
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
                _state.update { it.copy(error = error.errorCodeName) }
            }

            // Media3 plays a file even when it has no decoder for one of its tracks (picture or sound
            // just goes missing). Treat that as a failure so Auto can switch engines.
            override fun onTracksChanged(tracks: Tracks) {
                val missing = listOf(C.TRACK_TYPE_VIDEO to "video", C.TRACK_TYPE_AUDIO to "audio")
                    .firstOrNull { (type, _) ->
                        tracks.containsType(type) && !tracks.isTypeSupported(type, false)
                    }
                if (missing != null) _state.update { it.copy(error = "Unsupported ${missing.second} codec") }
            }
        })
        player.setMediaItem(MediaItem.fromUri(uri), startMs)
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
    }

    override fun setSpeed(speed: Float) = player.setPlaybackSpeed(speed)
    override fun release() = player.release()

    private companion object {
        fun renderers(context: Context, decoder: Decoder) = DefaultRenderersFactory(context)
            .setEnableDecoderFallback(true)
            .setMediaCodecSelector { mime, secure, tunneling ->
                val all = MediaCodecSelector.DEFAULT.getDecoderInfos(mime, secure, tunneling)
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
