package dev.anilbeesetti.nextplayer.feature.player.service

import android.app.PendingIntent
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.media.audiofx.LoudnessEnhancer
import android.net.Uri
import android.os.Bundle
import androidx.annotation.OptIn
import androidx.core.net.toUri
import androidx.media3.common.AudioAttributes
import androidx.media3.common.BundleListRetriever
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Player.DISCONTINUITY_REASON_AUTO_TRANSITION
import androidx.media3.common.Player.DISCONTINUITY_REASON_REMOVE
import androidx.media3.common.Player.DISCONTINUITY_REASON_SEEK
import androidx.media3.common.Timeline
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlaybackException
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import dev.anilbeesetti.nextplayer.feature.player.mod69.Mod69AudioProcessor
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.session.CommandButton
import androidx.media3.session.CommandButton.ICON_UNDEFINED
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult
import coil3.ImageLoader
import coil3.request.ImageRequest
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors
import dev.anilbeesetti.nextplayer.core.common.Logger
import dev.anilbeesetti.nextplayer.core.common.di.DiQualifiers
import dev.anilbeesetti.nextplayer.core.common.extensions.getFilenameFromUri
import dev.anilbeesetti.nextplayer.core.common.extensions.getLocalSubtitles
import dev.anilbeesetti.nextplayer.core.common.extensions.getPath
import dev.anilbeesetti.nextplayer.core.common.mod69.SafLibrary
import dev.anilbeesetti.nextplayer.core.data.repository.MediaRepository
import dev.anilbeesetti.nextplayer.core.data.repository.PreferencesRepository
import dev.anilbeesetti.nextplayer.core.media.network.NetworkUri
import dev.anilbeesetti.nextplayer.core.media.network.datasource.Mod69CloudFiles
import dev.anilbeesetti.nextplayer.core.media.network.datasource.NextDataSourceFactory
import dev.anilbeesetti.nextplayer.core.model.LoopMode
import dev.anilbeesetti.nextplayer.core.model.PlayerPreferences
import dev.anilbeesetti.nextplayer.core.model.Resume
import dev.anilbeesetti.nextplayer.core.ui.R as coreUiR
import dev.anilbeesetti.nextplayer.feature.player.PlayerActivity
import dev.anilbeesetti.nextplayer.feature.player.R
import dev.anilbeesetti.nextplayer.feature.player.extensions.addAdditionalSubtitleConfiguration
import dev.anilbeesetti.nextplayer.feature.player.extensions.audioDecoderMode
import dev.anilbeesetti.nextplayer.feature.player.extensions.audioTrackIndex
import dev.anilbeesetti.nextplayer.feature.player.extensions.copy
import dev.anilbeesetti.nextplayer.feature.player.extensions.externalAudio
import dev.anilbeesetti.nextplayer.feature.player.extensions.externalAudioIndex
import dev.anilbeesetti.nextplayer.feature.player.extensions.getManuallySelectedTrackIndex
import dev.anilbeesetti.nextplayer.feature.player.extensions.mod69IsLight
import dev.anilbeesetti.nextplayer.feature.player.extensions.mod69WithLight
import dev.anilbeesetti.nextplayer.feature.player.extensions.positionMs
import dev.anilbeesetti.nextplayer.feature.player.extensions.setExtras
import dev.anilbeesetti.nextplayer.feature.player.extensions.setIsScrubbingModeEnabled
import dev.anilbeesetti.nextplayer.feature.player.extensions.subtitleDelayMilliseconds
import dev.anilbeesetti.nextplayer.feature.player.extensions.subtitleSpeed
import dev.anilbeesetti.nextplayer.feature.player.extensions.subtitleTrackIndex
import dev.anilbeesetti.nextplayer.feature.player.extensions.switchTrack
import dev.anilbeesetti.nextplayer.feature.player.extensions.uriToSubtitleConfiguration
import dev.anilbeesetti.nextplayer.feature.player.extensions.videoDecoderMode
import dev.anilbeesetti.nextplayer.feature.player.extensions.videoZoom
import dev.anilbeesetti.nextplayer.feature.player.extensions.withExternalAudio
import dev.anilbeesetti.nextplayer.feature.player.model.DecoderTrackType
import dev.anilbeesetti.nextplayer.feature.player.utils.hasApiPosition
import dev.anilbeesetti.nextplayer.feature.player.utils.isExplicitPlaylistItem
import io.github.anilbeesetti.nextlib.media3ext.ffdecoder.DecoderManager
import io.github.anilbeesetti.nextlib.media3ext.ffdecoder.DecoderMode
import io.github.anilbeesetti.nextlib.media3ext.ffdecoder.NextRenderersFactory
import io.github.anilbeesetti.nextlib.media3ext.renderer.subtitleDelayMilliseconds
import io.github.anilbeesetti.nextlib.media3ext.renderer.subtitleSpeed
import io.github.anilbeesetti.nextlib.mediainfo.MediaInfoBuilder
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.guava.future
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.koin.android.ext.android.inject
import org.koin.core.qualifier.named

@OptIn(UnstableApi::class)
class PlayerService : MediaSessionService() {

    private val serviceScope: CoroutineScope = CoroutineScope(
        context =
            Dispatchers.Main + SupervisorJob(),
    )
    private val applicationScope: CoroutineScope by inject(named(DiQualifiers.APPLICATION_SCOPE))
    private var mediaSession: MediaSession? = null
    private var artworkLoadJob: Job? = null

    private val preferencesRepository: PreferencesRepository by inject()

    private val dataSourceFactory: NextDataSourceFactory by inject()

    private val mediaRepository: MediaRepository by inject()

    private val imageLoader: ImageLoader by inject()

    private val playerPreferences: PlayerPreferences
        get() = preferencesRepository.playerPreferences.value

    private val customCommands = CustomCommands.asSessionCommands()

    private var isMediaItemReady = false
    private var playbackRequestGeneration = 0L
    private var pendingMediaItemsRequest:
        ListenableFuture<MediaSession.MediaItemsWithStartPosition>? = null
    private var pendingAudioSelection: Pair<String, Uri>? = null

    private var loudnessEnhancer: LoudnessEnhancer? = null
    private var currentVolumeGain: Int = 0

    private val mod69AudioProcessor = Mod69AudioProcessor()
    private val mod69Handler by lazy {
        Mod69ServiceHandler(applicationContext, { mediaSession?.player }, mod69AudioProcessor)
    }
    private lateinit var decoderManager: DecoderManager
    private lateinit var trackSelector: DefaultTrackSelector
    private val decoderRecoveryManager = DecoderRecoveryManager()

    private val decoderAnalyticsListener = object : AnalyticsListener {
        override fun onEvents(player: Player, events: AnalyticsListener.Events) {
            publishDecoderState()
        }

        override fun onVideoDecoderInitialized(
            eventTime: AnalyticsListener.EventTime,
            decoderName: String,
            initializedTimestampMs: Long,
            initializationDurationMs: Long,
        ) {
            Logger.logInfo(
                tag = DECODER_LOG_TAG,
                message = "Video decoder initialized with requested=${decoderManager.videoMode} " +
                    "as ${decoderManager.activeVideoMode}: $decoderName",
            )
            decoderRecoveryManager.onDecoderInitialized(DecoderTrackType.VIDEO)
        }

        override fun onAudioDecoderInitialized(
            eventTime: AnalyticsListener.EventTime,
            decoderName: String,
            initializedTimestampMs: Long,
            initializationDurationMs: Long,
        ) {
            Logger.logInfo(
                tag = DECODER_LOG_TAG,
                message = "Audio decoder initialized with requested=${decoderManager.audioMode} " +
                    "as ${decoderManager.activeAudioMode}: $decoderName",
            )
            decoderRecoveryManager.onDecoderInitialized(DecoderTrackType.AUDIO)
        }

        override fun onTracksChanged(eventTime: AnalyticsListener.EventTime, tracks: Tracks) {
            val videoTracks = tracks.groups
                .filter { it.type == C.TRACK_TYPE_VIDEO }
                .joinToString { group ->
                    val mimeType = group.mediaTrackGroup.getFormat(0).sampleMimeType
                    "$mimeType(supported=${group.isSupported(true)}, selected=${group.isSelected})"
                }
            Logger.logInfo(
                tag = DECODER_LOG_TAG,
                message = "Video tracks: ${videoTracks.ifEmpty { "none" }}, " +
                    "unmapped=${trackSelector.unmappedTrackCount(C.TRACK_TYPE_VIDEO)}",
            )
        }

        override fun onRenderedFirstFrame(
            eventTime: AnalyticsListener.EventTime,
            output: Any,
            renderTimeMs: Long,
        ) {
            Logger.logInfo(
                tag = DECODER_LOG_TAG,
                message = "Rendered first frame with video=${decoderManager.activeVideoMode}",
            )
        }

        override fun onPlayerError(
            eventTime: AnalyticsListener.EventTime,
            error: PlaybackException,
        ) {
            Logger.logError(
                tag = DECODER_LOG_TAG,
                message = "Player error with requestedVideo=${decoderManager.videoMode}, " +
                    "activeVideo=${decoderManager.activeVideoMode}, " +
                    "requestedAudio=${decoderManager.audioMode}, " +
                    "activeAudio=${decoderManager.activeAudioMode}: ${error.message}",
            )
        }
    }

    private val playbackStateListener = object : Player.Listener {
        override fun onTimelineChanged(timeline: Timeline, reason: Int) {
            val player = mediaSession?.player as? ExoPlayer ?: return
            // Autoplay controls the implicit folder queue; explicitly chosen playlists play in full.
            player.pauseAtEndOfMediaItems = !playerPreferences.autoplay &&
                player.currentMediaItem?.isExplicitPlaylistItem != true
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            // 69 mod: HW+ / fast seek take effect without restarting the player
            (mediaSession?.player as? ExoPlayer)?.setSeekParameters(
                if (playerPreferences.mod69FastSeek || playerPreferences.mod69HwPlus) {
                    androidx.media3.exoplayer.SeekParameters.CLOSEST_SYNC
                } else {
                    // 69 mod: snap to a key frame up to 2 s before the target (smooth jumps); frame steps stay exact
                    androidx.media3.exoplayer.SeekParameters(2_000_000L, 300_000L)
                },
            )
            super.onMediaItemTransition(
                mediaItem,
                reason,
            )
            if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT) return
            restoreDecoderChoices(mediaItem = mediaItem)
            isMediaItemReady = false
            loadArtworkForCurrentMediaItem()
            if (mediaItem?.mod69IsLight == true) mod69CompleteNearby()
            mediaItem?.mediaMetadata?.let { metadata ->
                mediaSession?.player?.run {
                    playerSpecificSubtitleDelayMilliseconds =
                        metadata.subtitleDelayMilliseconds ?: run {
                            dev.anilbeesetti.nextplayer.feature.player.mod69.Mod69SubStore.init(this@PlayerService)
                            dev.anilbeesetti.nextplayer.feature.player.mod69.Mod69SubStore.state.value.defaultDelayMs
                        }
                    playerSpecificSubtitleSpeed = metadata.subtitleSpeed ?: 1f
                }

                metadata.positionMs?.takeIf {
                    mediaItem.hasApiPosition ||
                        (
                            playerPreferences.resume == Resume.YES &&
                                // 69 mod: optionally resume only the video you opened, not the next ones
                                !(
                                    playerPreferences.mod69ResumeFirstOnly &&
                                        reason != Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED
                                    )
                            )
                }?.let {
                    mediaSession?.player?.seekTo(it)
                }
            }
        }

        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int,
        ) {
            super.onPositionDiscontinuity(
                oldPosition,
                newPosition,
                reason,
            )
            val oldMediaItem = oldPosition.mediaItem ?: return

            when (reason) {
                DISCONTINUITY_REASON_SEEK,
                DISCONTINUITY_REASON_AUTO_TRANSITION,
                -> {
                    if (newPosition.mediaItem == null || oldMediaItem == newPosition.mediaItem) {
                        return
                    }

                    val updatedPosition =
                        oldPosition.positionMs.takeIf { reason == DISCONTINUITY_REASON_SEEK }
                            ?: C.TIME_UNSET
                    mediaSession?.player?.replaceMediaItem(
                        oldPosition.mediaItemIndex,
                        oldMediaItem.copy(positionMs = updatedPosition),
                    )
                    serviceScope.launch {
                        mediaRepository.updateMediumPosition(
                            uri = oldMediaItem.mediaId,
                            position = updatedPosition,
                        )
                    }
                }

                DISCONTINUITY_REASON_REMOVE -> {
                    serviceScope.launch {
                        val durationMs = oldMediaItem.mediaMetadata.durationMs
                        val isAtEnd =
                            durationMs != null && oldPosition.positionMs >= durationMs - 1000
                        mediaRepository.updateMediumPosition(
                            uri = oldMediaItem.mediaId,
                            position = if (isAtEnd) C.TIME_UNSET else oldPosition.positionMs,
                        )
                    }
                }

                else -> return
            }
        }

        override fun onTracksChanged(tracks: Tracks) {
            super.onTracksChanged(tracks)
            serviceScope.launch {
                mediaSession?.player?.currentTracks?.let(block = ::handleUnsupportedTracks)
            }
            if (!isMediaItemReady && tracks.groups.isNotEmpty()) {
                isMediaItemReady = true

                val player = mediaSession?.player ?: return
                val pending = pendingAudioSelection
                pendingAudioSelection = null
                if (pending != null && pending.first == player.currentMediaItem?.mediaId) {
                    val audioIndex =
                        player.currentMediaItem?.mediaMetadata?.externalAudio.orEmpty().indexOf(
                            pending.second,
                        )
                    val trackIndex = tracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }
                        .indexOfFirst { it.mediaTrackGroup.externalAudioIndex == audioIndex }
                    if (audioIndex >= 0 && trackIndex >= 0) {
                        player.switchTrack(
                            C.TRACK_TYPE_AUDIO,
                            trackIndex = trackIndex,
                        )
                    }
                }
                if (!playerPreferences.rememberSelections) return
                mediaSession?.player?.mediaMetadata?.audioTrackIndex?.takeIf {
                    pending == null
                }?.let {
                    mediaSession?.player?.switchTrack(
                        C.TRACK_TYPE_AUDIO,
                        trackIndex = it,
                    )
                }
                mediaSession?.player?.mediaMetadata?.subtitleTrackIndex?.let {
                    mediaSession?.player?.switchTrack(
                        C.TRACK_TYPE_TEXT,
                        trackIndex = it,
                    )
                }
            }
        }

        override fun onTrackSelectionParametersChanged(parameters: TrackSelectionParameters) {
            super.onTrackSelectionParametersChanged(parameters)
            val player = mediaSession?.player ?: return
            val currentMediaItem = player.currentMediaItem ?: return

            val audioTrackIndex = player.getManuallySelectedTrackIndex(C.TRACK_TYPE_AUDIO)
            val subtitleTrackIndex = player.getManuallySelectedTrackIndex(C.TRACK_TYPE_TEXT)

            if (audioTrackIndex != null) {
                serviceScope.launch {
                    mediaRepository.updateMediumAudioTrack(
                        uri = currentMediaItem.mediaId,
                        audioTrackIndex = audioTrackIndex,
                    )
                }
            }

            if (subtitleTrackIndex != null) {
                serviceScope.launch {
                    mediaRepository.updateMediumSubtitleTrack(
                        uri = currentMediaItem.mediaId,
                        subtitleTrackIndex = subtitleTrackIndex,
                    )
                }
            }

            player.replaceMediaItem(
                player.currentMediaItemIndex,
                currentMediaItem.copy(
                    audioTrackIndex = audioTrackIndex,
                    subtitleTrackIndex = subtitleTrackIndex,
                ),
            )
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            super.onPlaybackStateChanged(playbackState)

            val player = mediaSession?.player
            val shouldResetTrackSelectionParameters = playbackState == Player.STATE_ENDED ||
                (
                    playbackState == Player.STATE_IDLE &&
                        player?.mediaItemCount == 0
                    )
            if (shouldResetTrackSelectionParameters) {
                mediaSession?.player?.trackSelectionParameters = TrackSelectionParameters.DEFAULT
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            if (!error.isDecoderFailure) {
                decoderRecoveryManager.onNonDecoderError()
                return
            }

            val trackType = error.decoderTrackType() ?: run {
                decoderRecoveryManager.onNonDecoderError()
                return
            }
            handleDecoderFailure(trackType = trackType)
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            super.onPlayWhenReadyChanged(
                playWhenReady,
                reason,
            )

            if (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM) {
                if (mediaSession?.player?.repeatMode != Player.REPEAT_MODE_OFF) {
                    mediaSession?.player?.seekTo(0)
                    mediaSession?.player?.play()
                    return
                }
                mediaSession?.run {
                    player.clearMediaItems()
                    player.stop()
                }
                stopSelf()
            }
        }

        override fun onEvents(player: Player, events: Player.Events) {
            // Consecutive items can reuse the renderer without another first-frame callback.
            if (player.playbackState != Player.STATE_READY ||
                !events.containsAny(
                    Player.EVENT_MEDIA_ITEM_TRANSITION,
                    Player.EVENT_PLAYBACK_STATE_CHANGED,
                )
            ) {
                return
            }
            val currentMediaItem = player.currentMediaItem ?: return
            mod69CompleteNearby()
            val duration = player.duration.validDurationOrNull()
            // Update the media metadata duration so that it will be used later in position discontinuity handling
            player.replaceMediaItem(
                player.currentMediaItemIndex,
                currentMediaItem.copy(durationMs = duration ?: 0),
            )

            serviceScope.launch {
                mediaRepository.updateMediumLastPlayedTime(
                    uri = currentMediaItem.mediaId,
                    lastPlayedTime = System.currentTimeMillis(),
                    duration = duration,
                )
            }
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            super.onIsPlayingChanged(isPlaying)
            mediaSession?.run {
                serviceScope.launch {
                    mediaRepository.updateMediumPosition(
                        uri = player.currentMediaItem?.mediaId ?: return@launch,
                        position = player.currentPosition,
                    )
                }
            }
        }

        override fun onRepeatModeChanged(repeatMode: Int) {
            super.onRepeatModeChanged(repeatMode)
            serviceScope.launch {
                preferencesRepository.updatePlayerPreferences {
                    it.copy(
                        loopMode = when (repeatMode) {
                            Player.REPEAT_MODE_OFF -> LoopMode.OFF
                            Player.REPEAT_MODE_ONE -> LoopMode.ONE
                            Player.REPEAT_MODE_ALL -> LoopMode.ALL
                            else -> LoopMode.OFF
                        },
                    )
                }
            }
        }

        override fun onAudioSessionIdChanged(audioSessionId: Int) {
            super.onAudioSessionIdChanged(audioSessionId)
            if (!playerPreferences.enableVolumeBoost) return
            if (audioSessionId == C.AUDIO_SESSION_ID_UNSET) return
            try {
                loudnessEnhancer?.release()
                loudnessEnhancer = LoudnessEnhancer(audioSessionId)
                if (currentVolumeGain > 0) {
                    setEnhancerTargetGain(gain = currentVolumeGain)
                }
            } catch (e: Exception) {
                e.printStackTrace()
                loudnessEnhancer = null
            }
        }
    }

    private fun setEnhancerTargetGain(gain: Int) {
        val enhancer = loudnessEnhancer ?: return

        try {
            enhancer.setTargetGain(gain)
            enhancer.enabled = gain > 0
            currentVolumeGain = enhancer.targetGain.toInt()
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    // 69 mod: counts quick headset presses (1x play/pause, 2x next, 3x previous)
    private var mod69Presses = 0
    private val mod69PressHandler = android.os.Handler(android.os.Looper.getMainLooper())

    private val mediaSessionCallback = object : MediaSession.Callback {
        // 69 mod: headset / Bluetooth media buttons options
        override fun onMediaButtonEvent(
            session: MediaSession,
            controllerInfo: MediaSession.ControllerInfo,
            intent: Intent,
        ): Boolean {
            if (!playerPreferences.mod69MediaButtons) return true
            @Suppress("DEPRECATION")
            val event = intent.getParcelableExtra<android.view.KeyEvent>(Intent.EXTRA_KEY_EVENT) ?: return false
            val code = event.keyCode
            if (playerPreferences.mod69PlayToggles && code == android.view.KeyEvent.KEYCODE_MEDIA_PLAY) {
                if (event.action == android.view.KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                    val p = session.player
                    if (p.isPlaying) p.pause() else p.play()
                }
                return true
            }
            if (playerPreferences.mod69MultiPress &&
                (code == android.view.KeyEvent.KEYCODE_HEADSETHOOK || code == android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
            ) {
                if (event.action == android.view.KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                    mod69Presses++
                    mod69PressHandler.removeCallbacksAndMessages(null)
                    mod69PressHandler.postDelayed({
                        val p = session.player
                        when (mod69Presses) {
                            1 -> if (p.isPlaying) p.pause() else p.play()
                            2 -> p.seekToNextMediaItem()
                            else -> p.seekToPreviousMediaItem()
                        }
                        mod69Presses = 0
                    }, 450L)
                }
                return true
            }
            if (!playerPreferences.mod69NextPrevAsSeek) return false
            val step = playerPreferences.seekIncrement * 1000L
            val forward = when (event.keyCode) {
                android.view.KeyEvent.KEYCODE_MEDIA_NEXT, android.view.KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> true
                android.view.KeyEvent.KEYCODE_MEDIA_PREVIOUS, android.view.KeyEvent.KEYCODE_MEDIA_REWIND -> false
                else -> return false
            }
            if (event.action == android.view.KeyEvent.ACTION_DOWN) {
                val p = session.player
                val target = p.currentPosition + if (forward) step else -step
                p.seekTo(target.coerceIn(0L, if (p.duration > 0) p.duration else Long.MAX_VALUE))
            }
            return true
        }

        override fun onConnectAsync(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
        ): ListenableFuture<MediaSession.ConnectionResult> = Futures.immediateFuture(
            MediaSession.ConnectionResult.accept(
                MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS
                    .buildUpon()
                    .addSessionCommands(customCommands)
                    .build(),
                MediaSession.ConnectionResult.DEFAULT_PLAYER_COMMANDS,
            ),
        )

        override fun onSetMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>,
            startIndex: Int,
            startPositionMs: Long,
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            cancelPendingMediaItems()
            playbackRequestGeneration++
            val request = serviceScope.future {
                val updatedMediaItems = withContext(Dispatchers.Default) {
                    updatedMediaItemsWithMetadata(mediaItems = mediaItems, startIndex = startIndex)
                }
                MediaSession.MediaItemsWithStartPosition(
                    updatedMediaItems,
                    startIndex,
                    startPositionMs,
                )
            }
            pendingMediaItemsRequest = request
            request.addListener(
                {
                    if (pendingMediaItemsRequest === request) pendingMediaItemsRequest = null
                },
                MoreExecutors.directExecutor(),
            )
            return request
        }

        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>,
        ): ListenableFuture<MutableList<MediaItem>> = serviceScope.future(Dispatchers.Default) {
            // 69 mod: added behind the playing one, so none of them is needed right now
            val updatedMediaItems =
                updatedMediaItemsWithMetadata(mediaItems = mediaItems, startIndex = -1)
            return@future updatedMediaItems.toMutableList()
        }

        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand,
            args: Bundle,
        ): ListenableFuture<SessionResult> = serviceScope.future {
            val command = CustomCommands.fromSessionCommand(sessionCommand = customCommand)
                ?: return@future SessionResult(SessionError.ERROR_BAD_VALUE)

            when (command) {
                CustomCommands.ADD_SUBTITLE_TRACK -> {
                    val subtitleUri = args.getString(CustomCommands.SUBTITLE_TRACK_URI_KEY)?.toUri()
                        ?: return@future SessionResult(SessionError.ERROR_BAD_VALUE)

                    val newSubConfiguration = uriToSubtitleConfiguration(
                        uri = subtitleUri,
                        subtitleEncoding = playerPreferences.subtitleTextEncoding,
                    )
                    mediaSession?.player?.let { player ->
                        val currentMediaItem = player.currentMediaItem ?: return@let
                        val textTracks = player.currentTracks.groups.filter {
                            it.type == C.TRACK_TYPE_TEXT && it.isSupported
                        }

                        mediaRepository.updateMediumPosition(
                            uri = currentMediaItem.mediaId,
                            position = player.currentPosition,
                        )
                        mediaRepository.updateMediumSubtitleTrack(
                            uri = currentMediaItem.mediaId,
                            subtitleTrackIndex = textTracks.size,
                        )
                        mediaRepository.addExternalSubtitleToMedium(
                            uri = currentMediaItem.mediaId,
                            subtitleUri = subtitleUri,
                        )
                        player.addAdditionalSubtitleConfiguration(subtitle = newSubConfiguration)
                    }
                    return@future SessionResult(SessionResult.RESULT_SUCCESS)
                }

                CustomCommands.ADD_AUDIO_TRACK -> {
                    val uri = args.getString(CustomCommands.AUDIO_TRACK_URI_KEY)?.toUri()
                        ?.takeIf {
                            it.scheme == ContentResolver.SCHEME_CONTENT ||
                                it.scheme == ContentResolver.SCHEME_FILE
                        }
                        ?: return@future SessionResult(SessionError.ERROR_BAD_VALUE)
                    val player = session.player
                    val mediaItem = player.currentMediaItem
                        ?: return@future SessionResult(SessionError.ERROR_INVALID_STATE)
                    val hasAudio = withContext(Dispatchers.IO) {
                        runCatching {
                            contentResolver.openFileDescriptor(
                                uri,
                                "r",
                            )?.use { descriptor ->
                                MediaInfoBuilder().from(
                                    descriptor = descriptor,
                                ).build()?.let { info ->
                                    try {
                                        info.audioStreams.isNotEmpty()
                                    } finally {
                                        info.release()
                                    }
                                }
                            } == true
                        }.getOrDefault(defaultValue = false)
                    }
                    if (!hasAudio) return@future SessionResult(SessionError.ERROR_BAD_VALUE)
                    if (player.currentMediaItem?.mediaId != mediaItem.mediaId) {
                        return@future SessionResult(SessionError.ERROR_INVALID_STATE)
                    }
                    mediaRepository.addExternalAudioToMedium(
                        mediaItem.mediaId,
                        audioUri = uri,
                    )
                    val currentItem =
                        player.currentMediaItem?.takeIf { it.mediaId == mediaItem.mediaId }
                            ?: return@future SessionResult(SessionError.ERROR_INVALID_STATE)
                    val audio = (currentItem.mediaMetadata.externalAudio + uri).distinct()
                    pendingAudioSelection = currentItem.mediaId to uri
                    val updatedItem = currentItem.withExternalAudio(
                        uris = audio,
                    ).copy(positionMs = player.currentPosition)
                    val index = player.currentMediaItemIndex
                    player.addMediaItem(
                        index + 1,
                        updatedItem,
                    )
                    player.seekTo(
                        index + 1,
                        player.currentPosition,
                    )
                    player.removeMediaItem(index)
                    return@future SessionResult(SessionResult.RESULT_SUCCESS)
                }

                CustomCommands.SET_SKIP_SILENCE_ENABLED -> {
                    val enabled = args.getBoolean(CustomCommands.SKIP_SILENCE_ENABLED_KEY)
                    mediaSession?.player?.playerSpecificSkipSilenceEnabled = enabled
                    mediaSession?.sessionExtras =
                        Bundle(mediaSession?.sessionExtras ?: Bundle.EMPTY).apply {
                            putBoolean(
                                CustomCommands.SKIP_SILENCE_ENABLED_KEY,
                                enabled,
                            )
                        }
                    return@future SessionResult(SessionResult.RESULT_SUCCESS)
                }

                CustomCommands.GET_SKIP_SILENCE_ENABLED -> {
                    val enabled = mediaSession?.player?.playerSpecificSkipSilenceEnabled ?: false
                    return@future SessionResult(
                        SessionResult.RESULT_SUCCESS,
                        Bundle().apply {
                            putBoolean(
                                CustomCommands.SKIP_SILENCE_ENABLED_KEY,
                                enabled,
                            )
                        },
                    )
                }

                CustomCommands.SET_IS_SCRUBBING_MODE_ENABLED -> {
                    val enabled = args.getBoolean(CustomCommands.IS_SCRUBBING_MODE_ENABLED_KEY)
                    mediaSession?.player?.setIsScrubbingModeEnabled(enabled = enabled)
                    return@future SessionResult(SessionResult.RESULT_SUCCESS)
                }

                CustomCommands.IS_LOUDNESS_GAIN_SUPPORTED -> {
                    val isSupported = loudnessEnhancer != null
                    return@future SessionResult(
                        SessionResult.RESULT_SUCCESS,
                        Bundle().apply {
                            putBoolean(
                                CustomCommands.IS_LOUDNESS_GAIN_SUPPORTED_KEY,
                                isSupported,
                            )
                        },
                    )
                }

                CustomCommands.SET_LOUDNESS_GAIN -> {
                    val gain = args.getInt(
                        CustomCommands.LOUDNESS_GAIN_KEY,
                        0,
                    )
                    setEnhancerTargetGain(gain = gain)
                    return@future SessionResult(SessionResult.RESULT_SUCCESS)
                }

                CustomCommands.GET_LOUDNESS_GAIN -> {
                    return@future SessionResult(
                        SessionResult.RESULT_SUCCESS,
                        Bundle().apply {
                            putInt(
                                CustomCommands.LOUDNESS_GAIN_KEY,
                                currentVolumeGain,
                            )
                        },
                    )
                }

                CustomCommands.SET_VIDEO_DECODER_MODE -> {
                    val mode = args.decoderMode(CustomCommands.VIDEO_DECODER_MODE_KEY)
                        ?: return@future SessionResult(SessionResult.RESULT_ERROR_BAD_VALUE)
                    val player = mediaSession?.player as? ExoPlayer
                        ?: return@future SessionResult(SessionResult.RESULT_ERROR_INVALID_STATE)
                    decoderRecoveryManager.onUserSelection(
                        DecoderTrackType.VIDEO,
                        mode = mode,
                    )
                    selectDecoder(
                        DecoderTrackType.VIDEO,
                        mode = mode,
                    )
                    serviceScope.launch {
                        handleUnsupportedTrack(
                            player.currentTracks,
                            DecoderTrackType.VIDEO,
                        )
                    }
                    return@future SessionResult(SessionResult.RESULT_SUCCESS)
                }

                CustomCommands.SET_AUDIO_DECODER_MODE -> {
                    val mode = args.decoderMode(CustomCommands.AUDIO_DECODER_MODE_KEY)
                        ?: return@future SessionResult(SessionResult.RESULT_ERROR_BAD_VALUE)
                    val player = mediaSession?.player as? ExoPlayer
                        ?: return@future SessionResult(SessionResult.RESULT_ERROR_INVALID_STATE)
                    decoderRecoveryManager.onUserSelection(
                        DecoderTrackType.AUDIO,
                        mode = mode,
                    )
                    selectDecoder(
                        DecoderTrackType.AUDIO,
                        mode = mode,
                    )
                    serviceScope.launch {
                        handleUnsupportedTrack(
                            player.currentTracks,
                            DecoderTrackType.AUDIO,
                        )
                    }
                    return@future SessionResult(SessionResult.RESULT_SUCCESS)
                }

                CustomCommands.TRY_DECODER_FALLBACK -> {
                    val retry = decoderRecoveryManager.confirmFallback()
                        ?: return@future SessionResult(SessionResult.RESULT_ERROR_INVALID_STATE)
                    if (!retryDecoderWith(retry = retry)) {
                        decoderRecoveryManager.onNonDecoderError()
                        return@future SessionResult(SessionResult.RESULT_ERROR_INVALID_STATE)
                    }
                    return@future SessionResult(SessionResult.RESULT_SUCCESS)
                }

                CustomCommands.GET_SUBTITLE_DELAY -> {
                    val subtitleDelay =
                        mediaSession?.player?.playerSpecificSubtitleDelayMilliseconds ?: 0
                    return@future SessionResult(
                        SessionResult.RESULT_SUCCESS,
                        Bundle().apply {
                            putLong(
                                CustomCommands.SUBTITLE_DELAY_KEY,
                                subtitleDelay,
                            )
                        },
                    )
                }

                CustomCommands.SET_SUBTITLE_DELAY -> {
                    val subtitleDelay = args.getLong(CustomCommands.SUBTITLE_DELAY_KEY)
                    mediaSession?.player?.playerSpecificSubtitleDelayMilliseconds = subtitleDelay
                    return@future SessionResult(SessionResult.RESULT_SUCCESS)
                }

                CustomCommands.GET_SUBTITLE_SPEED -> {
                    val subtitleSpeed = mediaSession?.player?.playerSpecificSubtitleSpeed ?: 0f
                    return@future SessionResult(
                        SessionResult.RESULT_SUCCESS,
                        Bundle().apply {
                            putFloat(
                                CustomCommands.SUBTITLE_SPEED_KEY,
                                subtitleSpeed,
                            )
                        },
                    )
                }

                CustomCommands.SET_SUBTITLE_SPEED -> {
                    val subtitleSpeed = args.getFloat(CustomCommands.SUBTITLE_SPEED_KEY)
                    mediaSession?.player?.playerSpecificSubtitleSpeed = subtitleSpeed
                    return@future SessionResult(SessionResult.RESULT_SUCCESS)
                }

                CustomCommands.START_BACKGROUND_PLAYBACK -> {
                    return@future startBackgroundPlayback(
                        session,
                        args,
                    )
                }

                CustomCommands.STOP_PLAYER_SESSION -> {
                    savePositionAndStopSession()
                    return@future SessionResult(SessionResult.RESULT_SUCCESS)
                }

                CustomCommands.MOD69 -> {
                    return@future SessionResult(SessionResult.RESULT_SUCCESS, mod69Handler.handle(args))
                }
            }
        }
    }

    private suspend fun startBackgroundPlayback(
        session: MediaSession,
        args: Bundle,
    ): SessionResult {
        val requestGeneration = ++playbackRequestGeneration
        val items = try {
            val binder = args.getBinder(CustomCommands.BACKGROUND_MEDIA_ITEMS_KEY)
                ?: return SessionResult(SessionError.ERROR_BAD_VALUE)
            withContext(Dispatchers.Default) {
                BundleListRetriever.getList(binder).map { MediaItem.fromBundle(it) }
            }
        } catch (error: Exception) {
            if (error is kotlinx.coroutines.CancellationException) throw error
            return SessionResult(SessionError.ERROR_BAD_VALUE)
        }
        val index = args.getInt(
            CustomCommands.BACKGROUND_START_INDEX_KEY,
            0,
        )
        val position = args.getLong(
            CustomCommands.BACKGROUND_START_POSITION_KEY,
            C.TIME_UNSET,
        )

        @Suppress("DEPRECATION")
        val speed = (args.get(CustomCommands.PLAYBACK_SPEED_KEY) as? Number)?.toFloat()
        if (items.isEmpty() || index !in items.indices ||
            items.any { it.localConfiguration?.uri == null } ||
            (position < 0 && position != C.TIME_UNSET) ||
            (
                args.containsKey(CustomCommands.PLAYBACK_SPEED_KEY) &&
                    (speed == null || !speed.isFinite() || speed <= 0)
                )
        ) {
            return SessionResult(SessionError.ERROR_BAD_VALUE)
        }
        if (requestGeneration != playbackRequestGeneration || mediaSession !== session) {
            return SessionResult(SessionError.ERROR_INVALID_STATE)
        }
        cancelPendingMediaItems()
        val generation = ++playbackRequestGeneration
        val updatedItems = withContext(Dispatchers.Default) {
            updatedMediaItemsWithMetadata(mediaItems = items, startIndex = index)
        }
        if (generation != playbackRequestGeneration || mediaSession !== session) {
            return SessionResult(SessionError.ERROR_INVALID_STATE)
        }
        return session.player.run {
            setMediaItems(
                updatedItems,
                index,
                position,
            )
            speed?.let(::setPlaybackSpeed)
            prepare()
            play()
            SessionResult(
                SessionResult.RESULT_SUCCESS,
                Bundle().apply {
                    putString(
                        CustomCommands.BACKGROUND_MEDIA_URI_KEY,
                        currentMediaItem?.localConfiguration?.uri?.toString(),
                    )
                    putLong(
                        CustomCommands.BACKGROUND_POSITION_KEY,
                        currentPosition,
                    )
                    putLong(
                        CustomCommands.BACKGROUND_DURATION_KEY,
                        duration,
                    )
                },
            )
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? =
        mediaSession

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_RETAIN_PLAYBACK_GRANTS) {
            // A stop may arrive between the handoff acknowledgement and grant delivery.
            if (mediaSession?.player?.currentMediaItem == null) stopSelf(startId)
            // Keep the grant-bearing start record until stop so Android can revoke its grants.
            return START_REDELIVER_INTENT
        }
        return super.onStartCommand(
            intent,
            flags,
            startId,
        )
    }

    override fun onCreate() {
        super.onCreate()
        decoderManager = DecoderManager()
        val renderersFactory = object : NextRenderersFactory(applicationContext) {
            // 69 mod: add the sound processor (delay, mono/swap, fade, levelling)
            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioOutputPlaybackParams: Boolean,
            ): AudioSink? = DefaultAudioSink.Builder(context)
                .setEnableFloatOutput(enableFloatOutput)
                .setEnableAudioOutputPlaybackParameters(enableAudioOutputPlaybackParams)
                .setAudioProcessors(arrayOf(mod69AudioProcessor))
                .build()
        }.setDecoderManager(decoderManager = decoderManager)

        trackSelector = DefaultTrackSelector(applicationContext).apply {
            setParameters(
                buildUponParameters()
                    .setTunnelingEnabled(playerPreferences.enableTunneledPlayback)
                    .setPreferredAudioLanguage(playerPreferences.preferredAudioLanguage)
                    .setPreferredTextLanguage(playerPreferences.preferredSubtitleLanguage),
            )
        }

        NextDataSourceFactory.userAgent =
            playerPreferences.mod69UserAgent
        val mod69HwPlus = playerPreferences.mod69HwPlus
        val player = ExoPlayer.Builder(applicationContext)
            .apply {
                // 69 mod: start after a short buffer (MX-like quick start): 0.5 s instead of 2.5 s,
                // and refill faster after seeking. Cloud files keep a bigger buffer ahead.
                setLoadControl(
                    androidx.media3.exoplayer.DefaultLoadControl.Builder()
                        // big buffer ahead (90 s) so short rclone / network slow-downs don't stop the video
                        .setBufferDurationsMs(40_000, 90_000, 500, if (mod69HwPlus) 1_500 else 2_500)
                        .setPrioritizeTimeOverSizeThresholds(true)
                        .build(),
                )
                if (mod69HwPlus) experimentalSetDynamicSchedulingEnabled(true)
            }
            .setRenderersFactory(renderersFactory)
            .setTrackSelector(trackSelector)
            .setMediaSourceFactory(
                ExternalAudioMediaSourceFactory(
                    ApiMediaSourceFactory(
                        applicationContext,
                        dataSourceFactory,
                    ),
                ),
            )
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                    .build(),
                playerPreferences.requireAudioFocus,
            )
            .setHandleAudioBecomingNoisy(playerPreferences.pauseOnHeadsetDisconnect)
            .build()
            .also {
                it.setPlaybackSpeed(playerPreferences.defaultPlaybackSpeed)
                if (playerPreferences.mod69FastSeek || mod69HwPlus) {
                    it.setSeekParameters(androidx.media3.exoplayer.SeekParameters.CLOSEST_SYNC)
                } else {
                    it.setSeekParameters(androidx.media3.exoplayer.SeekParameters(2_000_000L, 300_000L))
                }
                it.addListener(playbackStateListener)
                it.pauseAtEndOfMediaItems = !playerPreferences.autoplay
                it.repeatMode = when (playerPreferences.loopMode) {
                    LoopMode.OFF -> Player.REPEAT_MODE_OFF
                    LoopMode.ONE -> Player.REPEAT_MODE_ONE
                    LoopMode.ALL -> Player.REPEAT_MODE_ALL
                }
            }

        decoderManager.attach(player = player)
        handler69Attach(player)
        player.addAnalyticsListener(decoderAnalyticsListener)

        try {
            mediaSession = MediaSession.Builder(
                this,
                player,
            ).apply {
                setSessionActivity(
                    PendingIntent.getActivity(
                        this@PlayerService,
                        0,
                        Intent(
                            this@PlayerService,
                            PlayerActivity::class.java,
                        ),
                        PendingIntent.FLAG_IMMUTABLE,
                    ),
                )
                setCallback(mediaSessionCallback)
                setCustomLayout(
                    listOf(
                        CommandButton.Builder(ICON_UNDEFINED)
                            .setCustomIconResId(coreUiR.drawable.ic_close)
                            .setDisplayName(getString(coreUiR.string.stop_player_session))
                            .setSessionCommand(CustomCommands.STOP_PLAYER_SESSION.sessionCommand)
                            .setEnabled(true)
                            .build(),
                    ),
                )
            }.build()
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = mediaSession?.player ?: return
        if (!player.playWhenReady || player.mediaItemCount == 0 ||
            player.playbackState == Player.STATE_ENDED
        ) {
            serviceScope.launch { savePositionAndStopSession() }
        }
    }

    private suspend fun savePositionAndStopSession() {
        cancelPendingMediaItems()
        val generation = ++playbackRequestGeneration
        mediaSession?.run {
            val mediaItem = player.currentMediaItem
            val position = player.currentPosition
            player.clearMediaItems()
            player.stop()
            mediaItem?.let {
                mediaRepository.updateMediumPosition(
                    uri = mediaItem.mediaId,
                    position = position,
                )
            }
        }
        if (generation == playbackRequestGeneration) stopSelf()
    }

    private fun cancelPendingMediaItems() {
        // Cancelling drains Media3's queued commands, which may submit another queue.
        while (true) {
            val request = pendingMediaItemsRequest ?: return
            pendingMediaItemsRequest = null
            request.cancel(false)
        }
    }

    private fun handler69Attach(player: Player) {
        android.os.Handler(android.os.Looper.getMainLooper()).post { mod69Handler.attach() }
    }

    override fun onDestroy() {
        cancelPendingMediaItems()
        super.onDestroy()
        artworkLoadJob?.cancel()
        mod69Handler.release()
        loudnessEnhancer?.release()
        loudnessEnhancer = null
        mediaSession?.run {
            player.clearMediaItems()
            player.stop()
            player.removeListener(playbackStateListener)
            decoderManager.detach()
            player.release()
            release()
            mediaSession = null
        }
        // Queue release before a new service can open another connection.
        applicationScope.launch(start = CoroutineStart.UNDISPATCHED) { dataSourceFactory.release() }
        serviceScope.cancel()
    }

    private fun Long.validDurationOrNull(): Long? = takeIf { it != C.TIME_UNSET && it >= 0 }

    /**
     * 69 mod: only the video that starts now is looked up completely. Before, every video of the folder
     * was (saved state, name, subtitle files in eight folders …) before the first one could play, which
     * took many seconds in big folders. The others follow in [mod69CompleteNearby].
     */
    private suspend fun updatedMediaItemsWithMetadata(
        mediaItems: List<MediaItem>,
        startIndex: Int,
    ): List<MediaItem> = supervisorScope {
        if (mediaItems.size == 1) return@supervisorScope listOf(completeMediaItem(mediaItems.first()))
        val first = if (startIndex == C.INDEX_UNSET) 0 else startIndex
        val starting = mediaItems.getOrNull(first)?.let { async { completeMediaItem(it) } }
        val states = mediaRepository.getAllVideoStates()
        val names = mediaRepository.loadedVideoNames()
        val others = mediaItems.mapIndexed { index, item ->
            if (index == first) null else lightMediaItem(item, states[item.mediaId], names[item.mediaId])
        }
        others.map { it ?: checkNotNull(starting).await() }
    }

    private fun lightMediaItem(
        mediaItem: MediaItem,
        videoState: dev.anilbeesetti.nextplayer.core.data.models.VideoState?,
        name: String?,
    ): MediaItem {
        val given = mediaItem.mediaMetadata
        val title = given.title ?: name
            ?: if (mediaItem.isNetworkMediaItem()) {
                mediaItem.mediaId.toUri().lastPathSegment.orEmpty()
            } else {
                getFilenameFromUri(uri = mediaItem.mediaId.toUri())
            }
        return mediaItem.buildUpon().setMediaMetadata(
            given.buildUpon()
                .setTitle(title)
                .setArtworkUri(given.artworkUri ?: getDefaultArtworkUri())
                .setExtras(
                    positionMs = given.positionMs ?: videoState?.position,
                    videoScale = given.videoZoom ?: videoState?.videoScale,
                    audioTrackIndex = given.audioTrackIndex ?: videoState?.audioTrackIndex,
                    subtitleTrackIndex = given.subtitleTrackIndex ?: videoState?.subtitleTrackIndex,
                    subtitleDelayMilliseconds = given.subtitleDelayMilliseconds
                        ?: videoState?.subtitleDelayMilliseconds,
                    subtitleSpeed = given.subtitleSpeed ?: videoState?.subtitleSpeed,
                    videoDecoderMode = given.videoDecoderMode,
                    audioDecoderMode = given.audioDecoderMode,
                )
                .build(),
        ).build().mod69WithLight(light = true)
    }

    private var mod69NearbyJob: Job? = null

    /** 69 mod: subtitle and audio files of the playing entry (when it was light), then the next and previous one. */
    private fun mod69CompleteNearby() {
        mod69NearbyJob?.cancel()
        mod69NearbyJob = serviceScope.launch {
            val player = mediaSession?.player ?: return@launch
            val current = player.currentMediaItemIndex
            for (index in listOf(current, player.nextMediaItemIndex, player.previousMediaItemIndex).distinct()) {
                if (index !in 0 until player.mediaItemCount) continue
                val light = player.getMediaItemAt(index)
                if (!light.mod69IsLight) continue
                val complete = withContext(Dispatchers.Default) { completeMediaItem(mediaItem = light) }
                // the queue may have changed meanwhile
                if (index !in 0 until player.mediaItemCount) continue
                val now = player.getMediaItemAt(index)
                if (now.mediaId != light.mediaId || !now.mod69IsLight) continue
                val hasMore = complete.localConfiguration?.subtitleConfigurations !=
                    now.localConfiguration?.subtitleConfigurations ||
                    complete.mediaMetadata.externalAudio.isNotEmpty()
                val playing = index == player.currentMediaItemIndex
                player.replaceMediaItem(
                    index,
                    when {
                        !hasMore -> now.mod69WithLight(light = false)
                        playing -> complete.copy(positionMs = player.currentPosition)
                        else -> complete
                    },
                )
            }
        }
    }

    /** 69 mod: subtitles from a cloud folder that were slow to arrive join the video while it plays. */
    private fun mod69AddLateSubtitles(
        mediaId: String,
        load: kotlinx.coroutines.Deferred<List<MediaItem.SubtitleConfiguration>>,
    ) {
        serviceScope.launch {
            val subtitles = runCatching { load.await() }.getOrNull()?.takeIf { it.isNotEmpty() } ?: return@launch
            val player = mediaSession?.player ?: return@launch
            val item = player.currentMediaItem?.takeIf { it.mediaId == mediaId } ?: return@launch
            val present = item.localConfiguration?.subtitleConfigurations.orEmpty()
            val missing = subtitles.filter { new -> present.none { it.id == new.id } }
            if (missing.isEmpty()) return@launch
            player.replaceMediaItem(
                player.currentMediaItemIndex,
                item.buildUpon().setSubtitleConfigurations(present + missing).build()
                    .copy(positionMs = player.currentPosition),
            )
        }
    }

    /**
     * 69 mod: subtitle files from a cloud folder are copied to the phone once. If the cloud is slow the
     * video starts without them and they are added a moment later.
     */
    private suspend fun mod69CloudSubtitles(
        mediaId: String,
        subtitles: List<Pair<Uri, String>>,
    ): List<MediaItem.SubtitleConfiguration> {
        if (subtitles.isEmpty()) return emptyList()
        val load = applicationScope.async(Dispatchers.IO) {
            subtitles.take(n = 8).map { (uri, name) ->
                async {
                    runCatching {
                        val copy = Mod69CloudSubtitle.copy(
                            context = applicationContext,
                            uri = uri,
                            name = name,
                        )
                        uriToSubtitleConfiguration(
                            uri = copy,
                            subtitleEncoding = playerPreferences.subtitleTextEncoding,
                            label = name,
                        ).buildUpon().setId(uri.toString()).build()
                    }.getOrNull()
                }
            }.awaitAll().filterNotNull()
        }
        withTimeoutOrNull(timeMillis = 1_200) { load.join() }
        if (load.isCompleted) return runCatching { load.await() }.getOrDefault(defaultValue = emptyList())
        mod69AddLateSubtitles(mediaId = mediaId, load = load)
        return emptyList()
    }

    private suspend fun completeMediaItem(mediaItem: MediaItem): MediaItem = supervisorScope {
        val uri = mediaItem.mediaId.toUri()
        val isNetwork = mediaItem.isNetworkMediaItem()

        val video = if (isNetwork) {
            null
        } else {
            mediaRepository.getVideoByUri(
                uri = mediaItem.mediaId,
            )
        }
        val videoState = mediaRepository.getVideoState(uri = mediaItem.mediaId)

        val externalSubs = videoState?.externalSubs ?: emptyList()
        val savedAudio = videoState?.externalAudio.orEmpty()
        val externalAudio = withContext(Dispatchers.IO) {
            savedAudio.filter { uri ->
                runCatching {
                    contentResolver.openAssetFileDescriptor(
                        uri,
                        "r",
                    )?.use { true } == true
                }
                    .getOrDefault(defaultValue = false)
            }
        }
        // 69 mod: the real path (the saved state only holds the uri, so subtitles next to the file were
        // missing from the second time on)
        val path = if (isNetwork) null else video?.path ?: getPath(uri = uri)
        val cloudSubs = path?.takeIf(predicate = SafLibrary::isVirtualPath)?.let {
            SafLibrary.subtitlesFor(this@PlayerService, it).filter { (sub, _) -> sub !in externalSubs }
        }.orEmpty()
        val cloudSubConfigurations = mod69CloudSubtitles(mediaId = mediaItem.mediaId, cloudSubs)
        val localSubs = if (!isNetwork) {
            path?.takeUnless(predicate = SafLibrary::isVirtualPath)?.let {
                File(it).getLocalSubtitles(
                    context = this@PlayerService,
                    excludeSubsList = externalSubs,
                )
            } ?: emptyList()
        } else {
            emptyList()
        }

        val existingSubConfigurations =
            mediaItem.localConfiguration?.subtitleConfigurations ?: emptyList()
        val subConfigurations = (localSubs + externalSubs).map { subtitleUri ->
            uriToSubtitleConfiguration(
                uri = subtitleUri,
                subtitleEncoding = playerPreferences.subtitleTextEncoding,
            )
        }

        // Local items get a placeholder now and their real artwork in the background;
        // network items have no thumbnail to extract, so keep any supplied artwork.
        val artworkUri = if (isNetwork) {
            mediaItem.mediaMetadata.artworkUri ?: getDefaultArtworkUri()
        } else {
            getDefaultArtworkUri()
        }

        val title =
            mediaItem.mediaMetadata.title ?: video?.nameWithExtension
                ?: getFilenameFromUri(uri = uri)
        val positionMs = mediaItem.mediaMetadata.positionMs ?: videoState?.position
        val videoScale = mediaItem.mediaMetadata.videoZoom ?: videoState?.videoScale
        val audioTrackIndex =
            mediaItem.mediaMetadata.audioTrackIndex ?: videoState?.audioTrackIndex
        val subtitleTrackIndex =
            mediaItem.mediaMetadata.subtitleTrackIndex ?: videoState?.subtitleTrackIndex
        val subtitleDelay =
            mediaItem.mediaMetadata.subtitleDelayMilliseconds
                ?: videoState?.subtitleDelayMilliseconds
        val subtitleSpeed =
            mediaItem.mediaMetadata.subtitleSpeed ?: videoState?.subtitleSpeed

        return@supervisorScope mediaItem.buildUpon().apply {
            setSubtitleConfigurations(existingSubConfigurations + subConfigurations + cloudSubConfigurations)
            setMediaMetadata(
                MediaMetadata.Builder().apply {
                    setTitle(title)
                    setArtworkUri(artworkUri)
                    setExtras(
                        positionMs = positionMs,
                        videoScale = videoScale,
                        audioTrackIndex = audioTrackIndex.takeIf {
                            externalAudio == savedAudio
                        },
                        subtitleTrackIndex = subtitleTrackIndex,
                        subtitleDelayMilliseconds = subtitleDelay,
                        subtitleSpeed = subtitleSpeed,
                        videoDecoderMode = mediaItem.mediaMetadata.videoDecoderMode,
                        audioDecoderMode = mediaItem.mediaMetadata.audioDecoderMode,
                    )
                }.build(),
            )
        }.build().withExternalAudio(uris = externalAudio)
    }

    private fun publishDecoderState() {
        val session = mediaSession ?: return
        val recoveryState = decoderRecoveryManager.state
        session.sessionExtras = Bundle(session.sessionExtras).apply {
            putString(
                CustomCommands.VIDEO_DECODER_MODE_KEY,
                decoderManager.activeVideoMode?.name,
            )
            putString(
                CustomCommands.AUDIO_DECODER_MODE_KEY,
                decoderManager.activeAudioMode?.name,
            )
            putString(
                CustomCommands.DECODER_RECOVERY_STATUS_KEY,
                recoveryState.status.name,
            )
            putString(
                CustomCommands.DECODER_RECOVERY_TRACK_TYPE_KEY,
                recoveryState.trackType?.name,
            )
            putString(
                CustomCommands.UNSUPPORTED_DECODER_MODE_KEY,
                recoveryState.unsupportedMode?.name,
            )
        }
    }

    private fun retryDecoderWith(retry: DecoderRetry): Boolean {
        val player = mediaSession?.player as? ExoPlayer ?: return false
        val shouldPrepare = player.playerError != null
        selectDecoder(
            retry.trackType,
            retry.mode,
        )
        if (shouldPrepare && player.mediaItemCount > 0) {
            player.prepare()
        }
        return true
    }

    private fun handleUnsupportedTracks(tracks: Tracks) {
        handleUnsupportedTrack(
            tracks = tracks,
            DecoderTrackType.VIDEO,
        )
        handleUnsupportedTrack(
            tracks = tracks,
            DecoderTrackType.AUDIO,
        )
    }

    private fun handleUnsupportedTrack(tracks: Tracks, trackType: DecoderTrackType) {
        val mediaTrackType = trackType.mediaTrackType
        val groups = tracks.groups.filter { it.type == mediaTrackType }
        val hasTrack =
            groups.isNotEmpty() || trackSelector.unmappedTrackCount(trackType = mediaTrackType) > 0
        if (!hasTrack || groups.any { it.isSupported(true) }) return

        handleDecoderFailure(trackType = trackType)
    }

    private fun handleDecoderFailure(trackType: DecoderTrackType) {
        val mode = when (trackType) {
            DecoderTrackType.VIDEO -> decoderManager.videoMode
            DecoderTrackType.AUDIO -> decoderManager.audioMode
        }
        val retry = decoderRecoveryManager.onDecoderFailure(
            trackType = trackType,
            mode = mode,
        )
        publishDecoderState()
        if (retry == null) return
        serviceScope.launch {
            if (!retryDecoderWith(retry = retry)) decoderRecoveryManager.onNonDecoderError()
        }
    }

    private fun selectDecoder(trackType: DecoderTrackType, mode: DecoderMode) {
        when (trackType) {
            DecoderTrackType.VIDEO -> decoderManager.selectVideoDecoder(mode = mode)
            DecoderTrackType.AUDIO -> decoderManager.selectAudioDecoder(mode = mode)
        }
        val player = mediaSession?.player
        val mediaItem = player?.currentMediaItem
        if (mediaItem != null) {
            val updatedItem = when (trackType) {
                DecoderTrackType.VIDEO -> mediaItem.copy(videoDecoderMode = mode)
                DecoderTrackType.AUDIO -> mediaItem.copy(audioDecoderMode = mode)
            }
            player.replaceMediaItem(
                player.currentMediaItemIndex,
                updatedItem,
            )
        }
        publishDecoderState()
    }

    private fun restoreDecoderChoices(mediaItem: MediaItem?) {
        val videoMode = mediaItem?.mediaMetadata?.videoDecoderMode
            // 69 mod: file types you set to start with the software decoder
            ?: if (mediaItem != null && mod69WantsSoftware(mediaItem)) DecoderMode.FFMPEG else DecoderMode.AUTO
        val audioMode = mediaItem?.mediaMetadata?.audioDecoderMode ?: DecoderMode.AUTO
        decoderRecoveryManager.onUserSelection(
            DecoderTrackType.VIDEO,
            mode = videoMode,
        )
        decoderRecoveryManager.onUserSelection(
            DecoderTrackType.AUDIO,
            mode = audioMode,
        )
        selectDecoder(
            DecoderTrackType.VIDEO,
            mode = videoMode,
        )
        selectDecoder(
            DecoderTrackType.AUDIO,
            mode = audioMode,
        )
    }

    private fun mod69WantsSoftware(mediaItem: MediaItem): Boolean {
        val types = playerPreferences.mod69SoftwareTypes.lowercase().split(' ', ',', ';').filter { it.isNotBlank() }
        if (types.isEmpty()) return false
        val names = listOf(
            mediaItem.mediaMetadata.title?.toString().orEmpty(),
            Uri.decode(mediaItem.mediaId.substringBefore('?')),
        )
        return types.any { type -> names.any { it.lowercase().endsWith(".${type.removePrefix(".")}") } }
    }

    private fun DefaultTrackSelector.unmappedTrackCount(trackType: Int): Int {
        val trackGroups = currentMappedTrackInfo?.unmappedTrackGroups ?: return 0
        return (0 until trackGroups.length).count { index -> trackGroups[index].type == trackType }
    }

    private fun PlaybackException.decoderTrackType(): DecoderTrackType? {
        val playbackError = this as? ExoPlaybackException ?: return null
        val formatTrackType = MimeTypes.getTrackType(playbackError.rendererFormat?.sampleMimeType)
        val mediaTrackType = formatTrackType.takeIf {
            it == C.TRACK_TYPE_VIDEO || it == C.TRACK_TYPE_AUDIO
        } ?: trackSelector.currentMappedTrackInfo
            ?.takeIf { playbackError.rendererIndex in 0 until it.rendererCount }
            ?.getRendererType(playbackError.rendererIndex)

        return when (mediaTrackType) {
            C.TRACK_TYPE_VIDEO -> DecoderTrackType.VIDEO
            C.TRACK_TYPE_AUDIO -> DecoderTrackType.AUDIO
            else -> null
        }
    }

    private fun getDefaultArtworkUri(): Uri = Uri.Builder().apply {
        val defaultArtwork = R.drawable.artwork_default
        scheme(ContentResolver.SCHEME_ANDROID_RESOURCE)
        authority(resources.getResourcePackageName(defaultArtwork))
        appendPath(resources.getResourceTypeName(defaultArtwork))
        appendPath(resources.getResourceEntryName(defaultArtwork))
    }.build()

    private fun loadArtworkForCurrentMediaItem() {
        artworkLoadJob?.cancel()
        artworkLoadJob = serviceScope.launch(Dispatchers.Main) {
            val player = mediaSession?.player ?: return@launch
            val currentMediaItem = player.currentMediaItem ?: return@launch
            if (currentMediaItem.mediaMetadata.artworkData != null) return@launch

            val artworkUri = loadArtworkForMediaItem(mediaItem = currentMediaItem)
                ?: getDefaultArtworkUri()

            val updatedPlayer = mediaSession?.player ?: return@launch
            val updatedMediaItem = updatedPlayer.currentMediaItem ?: return@launch
            if (updatedMediaItem.mediaId != currentMediaItem.mediaId) return@launch

            updatedPlayer.replaceMediaItem(
                updatedPlayer.currentMediaItemIndex,
                updatedMediaItem.withArtwork(uri = artworkUri),
            )
        }
    }
    private suspend fun loadArtworkForMediaItem(mediaItem: MediaItem): Uri? =
        withContext(Dispatchers.IO) {
            val defaultArtwork = getDefaultArtworkUri()
            val uri = mediaItem.mediaMetadata.artworkUri
                ?.takeUnless { it == defaultArtwork }
                ?: if (mediaItem.isNetworkMediaItem()) {
                    return@withContext null
                } else {
                    mediaItem.mediaId.toUri()
                }
            // 69 mod: never read a cloud video a second time for its picture; only use a saved one
            if (Mod69CloudFiles.handles(context = this@PlayerService, uri = uri)) {
                return@withContext imageLoader.diskCache?.openSnapshot(uri.toString())?.use { snapshot ->
                    snapshot.data.toFile().toUri()
                }
            }
            return@withContext try {
                val request = ImageRequest.Builder(context = this@PlayerService)
                    .data(data = uri)
                    .size(
                        width = 512,
                        height = 512,
                    )
                    .build()
                imageLoader.execute(request = request)
                val diskCache = imageLoader.diskCache ?: return@withContext null
                return@withContext diskCache.openSnapshot(uri.toString())?.use { snapshot ->
                    snapshot.data.toFile().toUri()
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                null
            }
        }

    private fun MediaItem.isNetworkMediaItem(): Boolean {
        val uri = localConfiguration?.uri ?: return false
        return uri.scheme?.lowercase() in REMOTE_SCHEMES || NetworkUri.isNetworkUri(uri = uri)
    }

    private fun MediaItem.withArtwork(uri: Uri): MediaItem = buildUpon()
        .setMediaMetadata(
            mediaMetadata.buildUpon()
                .setArtworkUri(uri)
                .build(),
        )
        .build()
}

internal val PlaybackException.isDecoderFailure: Boolean
    get() = when (errorCode) {
        PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
        PlaybackException.ERROR_CODE_DECODER_QUERY_FAILED,
        PlaybackException.ERROR_CODE_DECODING_FAILED,
        PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES,
        PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
        PlaybackException.ERROR_CODE_DECODING_RESOURCES_RECLAIMED,
        -> true

        else -> false
    }

private val DecoderTrackType.mediaTrackType: Int
    get() = when (this) {
        DecoderTrackType.VIDEO -> C.TRACK_TYPE_VIDEO
        DecoderTrackType.AUDIO -> C.TRACK_TYPE_AUDIO
    }

private const val DECODER_LOG_TAG = "Decoder"

@get:UnstableApi
@set:UnstableApi
private var Player.playerSpecificSkipSilenceEnabled: Boolean
    @OptIn(UnstableApi::class)
    get() = when (this) {
        is ExoPlayer -> this.skipSilenceEnabled
        else -> false
    }
    set(value) {
        when (this) {
            is ExoPlayer -> this.skipSilenceEnabled = value
        }
    }

@get:UnstableApi
@set:UnstableApi
private var Player.playerSpecificSubtitleDelayMilliseconds: Long
    @OptIn(UnstableApi::class)
    get() = when (this) {
        is ExoPlayer -> this.subtitleDelayMilliseconds
        else -> 0L
    }
    set(value) {
        when (this) {
            is ExoPlayer -> this.subtitleDelayMilliseconds = value
        }
    }

@get:UnstableApi
@set:UnstableApi
private var Player.playerSpecificSubtitleSpeed: Float
    @OptIn(UnstableApi::class)
    get() = when (this) {
        is ExoPlayer -> this.subtitleSpeed
        else -> 0f
    }
    set(value) {
        when (this) {
            is ExoPlayer -> this.subtitleSpeed = value
        }
    }

/** Schemes Media3 streams over the network itself, as opposed to reading from local storage. */
private val REMOTE_SCHEMES = setOf(
    "http",
    "https",
    "rtsp",
)
