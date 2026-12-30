package io.github.linnnnnn42.tagtunesa.playback

import android.app.PendingIntent
import android.content.Intent
import android.os.Bundle
import android.os.Process
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import io.github.linnnnnn42.tagtunesa.MainActivity
import io.github.linnnnnn42.tagtunesa.TagTunesApp
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Hosts the player so that music keeps playing in the background, with media notification,
 * lock-screen, headset and Bluetooth controls provided by the media session.
 */
class PlaybackService : MediaSessionService() {
    private var session: MediaSession? = null
    private var tracker: PlayTracker? = null
    private var statusBarLyrics: StatusBarLyrics? = null
    private var iconsJob: Job? = null
    private var zenJob: Job? = null

    /** Zen mode is running: see [onUpdateNotification]. */
    @Volatile private var zenRunning = false

    /** The notification's play controls use the app's rounded icons (a setting). */
    @Volatile private var roundedIcons = true

    @OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()
        val player = ExoPlayer.Builder(this)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                /* handleAudioFocus = */ true,
            )
            .setHandleAudioBecomingNoisy(true) // pause when headphones are unplugged
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()
        // Shuffled queues start with the song playback starts from, so none of them is skipped.
        // Turning shuffle on reshuffles the queue the same way, after the song that is playing.
        val shuffleOrder = StartFirstShuffleOrder()
        player.setShuffleOrder(shuffleOrder)
        player.addListener(object : Player.Listener {
            override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
                if (shuffleModeEnabled && player.mediaItemCount > 0) {
                    player.setShuffleOrder(shuffleOrder.startingAt(player.mediaItemCount, player.currentMediaItemIndex))
                }
            }
        })

        val openApp = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java)
                .setAction(MainActivity.ACTION_OPEN_PLAYER)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        session = MediaSession.Builder(this, player)
            .setSessionActivity(openApp)
            .setCallback(Callback(player, shuffleOrder))
            .build()

        val container = (application as TagTunesApp).container
        tracker = PlayTracker(player, container.playStats, container.appScope).also { it.start() }

        val notifications = RoundedNotificationProvider(this) { roundedIcons }
        iconsJob = container.appScope.launch {
            container.settings.settings.map { it.roundedNotificationIcons }.distinctUntilChanged().collect {
                if (it == roundedIcons) return@collect
                roundedIcons = it
                triggerNotificationUpdate()
            }
        }
        zenJob = container.appScope.launch {
            container.zen.state.map { it != null }.distinctUntilChanged().collect {
                zenRunning = it
                // However the session ended, the music isn't left turned down or faded out: Zen mode
                // alone moves the volume, and what it sent as it was stopped may not have come through.
                if (!it) player.volume = 1f
                triggerNotificationUpdate()
            }
        }
        if (FlymeTicker.isSupported) {
            val lyrics = StatusBarLyrics(player, container.database.songDao(), container.settings.settings, container.appScope) {
                triggerNotificationUpdate()
            }
            setMediaNotificationProvider(LyricTickerNotificationProvider(notifications) { lyrics.line })
            statusBarLyrics = lyrics.also { it.start() }
        } else {
            setMediaNotificationProvider(notifications)
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    /**
     * While Zen mode runs, the player stays a foreground service through quiet phases and pauses,
     * however long. Media3 lets it go 10 minutes after playback pauses, and from then on Android
     * 12+ may refuse to bring it back to the foreground from the background when the next phase's
     * music starts: the music would play (Zen mode's own service keeps the app alive) without its
     * notification and lock-screen controls.
     *
     * Media3 lets it go at once when the queue is empty, as after all songs of a phase were deleted.
     * The notification then stays as it was until the next phase's music, or the session's end.
     */
    override fun onUpdateNotification(session: MediaSession, startInForegroundRequired: Boolean) {
        if (zenRunning && session.player.mediaItemCount == 0) return
        super.onUpdateNotification(session, startInForegroundRequired || zenRunning)
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        // Zen mode goes on without the app's screens, and its music with it.
        if (zenRunning) return
        val player = session?.player
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0 ||
            player.playbackState == Player.STATE_ENDED
        ) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        tracker?.stop()
        tracker = null
        statusBarLyrics?.stop()
        statusBarLyrics = null
        iconsJob?.cancel()
        iconsJob = null
        zenJob?.cancel()
        zenJob = null
        session?.run {
            player.release()
            release()
        }
        session = null
        super.onDestroy()
    }

    @OptIn(UnstableApi::class)
    private class Callback(
        private val player: ExoPlayer,
        private val shuffleOrder: StartFirstShuffleOrder,
    ) : MediaSession.Callback {
        /**
         * This app's controllers may take songs out of the queue and tell what is new of them; Zen mode's may also
         * plan the next one's shuffle order.
         */
        override fun onConnect(session: MediaSession, controller: MediaSession.ControllerInfo): MediaSession.ConnectionResult {
            if (controller.uid != Process.myUid()) return super.onConnect(session, controller)
            val commands = MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS.buildUpon().add(REMOVE_SONGS).add(UPDATE_SONGS)
            if (controller.connectionHints.getBoolean(HINT_ZEN)) commands.add(PLAN_SHUFFLE_ORDER)
            return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                .setAvailableSessionCommands(commands.build())
                .build()
        }

        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand,
            args: Bundle,
        ): ListenableFuture<SessionResult> {
            if (customCommand.customAction == REMOVE_SONGS.customAction) {
                player.removeSongs(args.getLongArray(KEY_SONG_IDS)?.toSet().orEmpty(), shuffleOrder)
                return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
            }
            if (customCommand.customAction == UPDATE_SONGS.customAction) {
                player.updateMetadata(args.toSongMetadata())
                return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
            }
            if (customCommand.customAction != PLAN_SHUFFLE_ORDER.customAction) {
                return super.onCustomCommand(session, controller, customCommand, args)
            }
            val order = args.getIntArray(KEY_ORDER)
            val planned = order != null && shuffleOrder.planNext(order)
            return Futures.immediateFuture(
                SessionResult(if (planned) SessionResult.RESULT_SUCCESS else SessionError.ERROR_BAD_VALUE),
            )
        }

        /** Items coming from controllers may lack their uri; restore it from the request metadata. */
        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>,
        ): ListenableFuture<MutableList<MediaItem>> = Futures.immediateFuture(
            mediaItems.map { item ->
                if (item.localConfiguration != null) item
                else item.buildUpon().setUri(item.requestMetadata.mediaUri).build()
            }.toMutableList(),
        )
    }

    internal companion object {
        /** A connection hint: the controller is Zen mode's (see [ZenEngine]). */
        const val HINT_ZEN = "io.github.linnnnnn42.tagtunesa.ZEN"

        /**
         * Zen mode's: shuffle the next queue it sets in the order given as [KEY_ORDER], an IntArray
         * of the queue's indices, rather than anew (see [StartFirstShuffleOrder.planNext]).
         */
        val PLAN_SHUFFLE_ORDER = SessionCommand("io.github.linnnnnn42.tagtunesa.PLAN_SHUFFLE_ORDER", Bundle.EMPTY)
        const val KEY_ORDER = "order"

        /**
         * Takes the songs [KEY_SONG_IDS], a LongArray, out of the queue (see [removeSongs]). Done here, since a
         * controller would have to send a command for each place in the queue.
         */
        val REMOVE_SONGS = SessionCommand("io.github.linnnnnn42.tagtunesa.REMOVE_SONGS", Bundle.EMPTY)
        const val KEY_SONG_IDS = "songIds"

        /** Gives songs in the queue other metadata, see [updateMetadata] and [toBundle]. Done here for the same reason. */
        val UPDATE_SONGS = SessionCommand("io.github.linnnnnn42.tagtunesa.UPDATE_SONGS", Bundle.EMPTY)
    }
}
