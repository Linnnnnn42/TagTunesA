package io.github.linnnnnn42.tagtunesa.playback

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.CommandButton
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import com.google.common.collect.ImmutableList
import io.github.linnnnnn42.tagtunesa.R

/**
 * The media notification with the app's own rounded previous / play / pause / next icons, the
 * ones the player uses, in place of Media3's square-cornered ones while [rounded] is on.
 *
 * Systems that draw the notification's own action icons (Flyme's lock screen and notification
 * shade, Android 12 and older) show them; stock Android 13+ draws its own icons for these four.
 */
@OptIn(UnstableApi::class)
class RoundedNotificationProvider(
    context: Context,
    private val rounded: () -> Boolean,
) : DefaultMediaNotificationProvider(context) {
    override fun getMediaButtons(
        session: MediaSession,
        playerCommands: Player.Commands,
        mediaButtonPreferences: ImmutableList<CommandButton>,
        showPauseButton: Boolean,
    ): ImmutableList<CommandButton> {
        val buttons = super.getMediaButtons(session, playerCommands, mediaButtonPreferences, showPauseButton)
        if (!rounded()) return buttons
        return ImmutableList.copyOf(buttons.map { it.withRoundedIcon() })
    }

    private fun CommandButton.withRoundedIcon(): CommandButton {
        // Only the player's own buttons: custom ones carry icons of their own.
        if (sessionCommand != null || playerCommand == Player.COMMAND_INVALID) return this
        val iconRes = ROUNDED_ICONS[icon] ?: return this
        return CommandButton.Builder(icon)
            .setCustomIconResId(iconRes)
            .setPlayerCommand(playerCommand)
            .setDisplayName(displayName)
            .setExtras(extras)
            .setEnabled(isEnabled)
            .setSlots(*slots.toArray())
            .build()
    }

    private companion object {
        val ROUNDED_ICONS = mapOf(
            CommandButton.ICON_PREVIOUS to R.drawable.ic_notification_previous,
            CommandButton.ICON_PLAY to R.drawable.ic_notification_play,
            CommandButton.ICON_PAUSE to R.drawable.ic_notification_pause,
            CommandButton.ICON_NEXT to R.drawable.ic_notification_next,
        )
    }
}
