package io.github.linnnnnn42.tagtunesa.playback

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import android.view.View
import android.widget.RemoteViews
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import io.github.linnnnnn42.tagtunesa.MainActivity
import io.github.linnnnnn42.tagtunesa.R
import io.github.linnnnnn42.tagtunesa.TagTunesApp
import io.github.linnnnnn42.tagtunesa.domain.ZenPhaseKind
import io.github.linnnnnn42.tagtunesa.domain.zenClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

/**
 * Keeps a Zen session going while the app is in the background and the screen is off: a
 * foreground service with its own notification (the phase and a countdown, a tap opens the Zen
 * page), holding a partial wake lock while the timer runs so phases change and bells ring on time,
 * silent phases included. The session itself is a [ZenEngine]; the app talks to it through
 * [ZenHub].
 */
class ZenService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val hub get() = (application as TagTunesApp).container.zen
    private var engine: ZenEngine? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var lastShown: ZenState? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        NotificationManagerCompat.from(this).createNotificationChannel(
            NotificationChannelCompat.Builder(CHANNEL_ID, NotificationManagerCompat.IMPORTANCE_LOW)
                .setName(getString(R.string.zen_title))
                .setShowBadge(false)
                .build(),
        )
        wakeLock = (getSystemService(POWER_SERVICE) as PowerManager)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "TagTunes:zen")
            .apply { setReferenceCounted(false) }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Each start through startForegroundService must be answered by startForeground.
        showForeground(notification(hub.state.value))
        val request = hub.takePending()
        if (engine == null) {
            if (request == null) {
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            val shown = (application as TagTunesApp).container.shownArtists
            val engine = ZenEngine(this, request, ZenBellPlayer(this)::ring, ::onState, hub::ran, shownArtists = { shown.value })
            this.engine = engine
            hub.attach(engine)
            engine.start(scope)
        }
        return START_NOT_STICKY
    }

    private fun onState(state: ZenState?) {
        hub.publish(state)
        if (state == null) {
            engine?.let { hub.detach(it) }
            engine = null
            releaseWakeLock()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return
        }
        updateWakeLock(state)
        if (state.shownDiffersFrom(lastShown)) {
            lastShown = state
            showForeground(notification(state))
        }
    }

    /** Only what the notification shows: its countdown runs by itself. */
    private fun ZenState.shownDiffersFrom(other: ZenState?): Boolean =
        other == null || phase != other.phase || paused != other.paused || ending != other.ending ||
            changing != other.changing ||
            // The countdown drifts from the clock only when the phase starts or resumes.
            kotlin.math.abs((atElapsed + remainingMs) - (other.atElapsed + other.remainingMs)) > 1_500

    private fun updateWakeLock(state: ZenState) {
        val lock = wakeLock ?: return
        if (state.paused && !state.changing) {
            releaseWakeLock()
        } else {
            // Until a little after the phase is due to end; renewed at every change.
            lock.acquire(state.remainingMs + WAKE_LOCK_SLACK_MS)
        }
    }

    private fun releaseWakeLock() {
        wakeLock?.takeIf { it.isHeld }?.release()
    }

    private fun showForeground(notification: Notification) {
        ServiceCompat.startForeground(
            this,
            NOTIFICATION_ID,
            notification,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK else 0,
        )
    }

    private fun notification(state: ZenState?): Notification {
        val open = PendingIntent.getActivity(
            this,
            REQUEST_OPEN,
            Intent(this, MainActivity::class.java)
                .setAction(MainActivity.ACTION_OPEN_ZEN)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_zen)
            .setContentIntent(open)
            .setOngoing(true)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_STOPWATCH)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            // The time is in the body, not glued to the app's name in the header (as on Flyme).
            .setShowWhen(false)
        if (state == null) return builder.setContentTitle(getString(R.string.zen_title)).build()
        val status = statusLine(this, state)
        val now = SystemClock.elapsedRealtime()
        val left = state.remainingAt(now)
        val until = getString(untilRes(state))
        // Counting down by itself while the phase runs; still while it is paused, changing or ending.
        val ticking = !state.paused && !state.ending && !state.changing
        val note = when {
            state.ending -> getString(R.string.zen_ending)
            state.paused -> getString(R.string.zen_paused_left, zenClock(left))
            else -> getString(untilRes(state), zenClock(left))
        }
        val views = RemoteViews(packageName, R.layout.notification_zen).apply {
            setTextViewText(R.id.zen_status, status)
            if (ticking) {
                setChronometer(R.id.zen_countdown, now + left, until, true)
                setChronometerCountDown(R.id.zen_countdown, true)
                setViewVisibility(R.id.zen_countdown, View.VISIBLE)
                setViewVisibility(R.id.zen_note, View.GONE)
            } else {
                setChronometer(R.id.zen_countdown, now + left, until, false)
                setViewVisibility(R.id.zen_countdown, View.GONE)
                setTextViewText(R.id.zen_note, note)
                setViewVisibility(R.id.zen_note, View.VISIBLE)
            }
        }
        return builder
            .setContentTitle(status)
            .setContentText(note)
            .setStyle(NotificationCompat.DecoratedCustomViewStyle())
            .setCustomContentView(views)
            .build()
    }

    override fun onDestroy() {
        engine?.let { hub.detach(it) }
        engine = null
        scope.cancel()
        releaseWakeLock()
        super.onDestroy()
    }

    companion object {
        /** What the countdown leads to: "%s 后休息", "%s 后专注", or "%s 后结束" in the last phase. */
        internal fun untilRes(state: ZenState): Int = when (state.next) {
            ZenPhaseKind.Focus -> R.string.zen_until_focus
            ZenPhaseKind.Rest -> R.string.zen_until_break
            null -> R.string.zen_until_end
        }

        private const val CHANNEL_ID = "zen"
        private const val NOTIFICATION_ID = 2001
        private const val REQUEST_OPEN = 1

        /** Enough for the fades and as many bells in a row as a flow can have, at their longest. */
        private const val WAKE_LOCK_SLACK_MS = 300_000L

        /** "专注 · 第 2 / 4 轮", or with no limit "专注 · 第 2 轮". */
        fun statusLine(context: Context, state: ZenState): String {
            val phase = context.getString(
                if (state.phase.kind == ZenPhaseKind.Focus) R.string.zen_phase_focus else R.string.zen_phase_rest,
            )
            val round = state.rounds?.let { context.getString(R.string.zen_round_of, state.phase.round, it) }
                ?: context.getString(R.string.zen_round, state.phase.round)
            return context.getString(R.string.zen_status, phase, round)
        }
    }
}
