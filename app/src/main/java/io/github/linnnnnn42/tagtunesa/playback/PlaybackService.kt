package io.github.linnnnnn42.tagtunesa.playback

import android.app.PendingIntent
import android.content.Intent
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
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
            .setCallback(Callback)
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

    override fun onTaskRemoved(rootIntent: Intent?) {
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
        session?.run {
            player.release()
            release()
        }
        session = null
        super.onDestroy()
    }

    private object Callback : MediaSession.Callback {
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
}
