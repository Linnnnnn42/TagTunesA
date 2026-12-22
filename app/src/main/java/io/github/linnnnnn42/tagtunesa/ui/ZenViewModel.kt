package io.github.linnnnnn42.tagtunesa.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.linnnnnn42.tagtunesa.AppContainer
import io.github.linnnnnn42.tagtunesa.domain.ZenClockMode
import io.github.linnnnnn42.tagtunesa.domain.ZenConfig
import io.github.linnnnnn42.tagtunesa.domain.ZenDisplay
import io.github.linnnnnn42.tagtunesa.domain.ZenStage
import io.github.linnnnnn42.tagtunesa.domain.ZenStyle
import io.github.linnnnnn42.tagtunesa.playback.ZenMusic
import io.github.linnnnnn42.tagtunesa.playback.ZenPlaylist
import io.github.linnnnnn42.tagtunesa.playback.ZenState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Zen mode's page: its setup, kept as it is left, and the running session. */
class ZenViewModel(container: AppContainer) : ViewModel() {
    private val settings = container.settings
    private val hub = container.zen

    /** The setup as edited; null until it is loaded. Edits show at once and are saved behind. */
    private val _config = MutableStateFlow<ZenConfig?>(null)
    val config: StateFlow<ZenConfig?> = _config.asStateFlow()

    /** How the running session's page looks; null until it is loaded. Saved behind, like the setup. */
    private val _display = MutableStateFlow<ZenDisplay?>(null)
    val display: StateFlow<ZenDisplay?> = _display.asStateFlow()

    /** The running session, null when none runs. */
    val state: StateFlow<ZenState?> = hub.state

    /** The last session was stopped by the system (its process killed): told once, on opening. */
    private val _interrupted = MutableStateFlow(false)
    val interrupted: StateFlow<Boolean> = _interrupted.asStateFlow()

    init {
        viewModelScope.launch { _config.value = settings.zenConfig.first() }
        viewModelScope.launch { _display.value = settings.zenDisplay.first() }
        viewModelScope.launch { if (hub.takeInterrupted()) _interrupted.value = true }
    }

    fun interruptedShown() {
        _interrupted.value = false
    }

    fun update(transform: (ZenConfig) -> ZenConfig) {
        val current = _config.value ?: return
        val next = transform(current)
        if (next == current) return
        _config.value = next
        viewModelScope.launch { settings.setZenConfig(next) }
    }

    fun setStyle(style: ZenStyle) = updateDisplay { it.copy(style = style) }

    fun setClock(clock: ZenClockMode) = updateDisplay { it.copy(clock = clock) }

    fun setKeepScreenOn(value: Boolean) = updateDisplay { it.copy(keepScreenOn = value) }

    private fun updateDisplay(transform: (ZenDisplay) -> ZenDisplay) {
        val current = _display.value ?: return
        val next = transform(current)
        if (next == current) return
        _display.value = next
        viewModelScope.launch { settings.setZenDisplay(next) }
    }

    /**
     * Starts a session with each phase's songs as [presets] give them now: in the app's sort order
     * (shuffled when that is the order). A phase whose preset is gone or empty stays quiet.
     */
    fun start(presets: List<PresetCard>) {
        val config = _config.value ?: return
        fun playlist(stage: ZenStage): ZenPlaylist? {
            if (!stage.music) return null
            val preset = presets.firstOrNull { it.id == stage.presetId } ?: return null
            return preset.songs.takeIf { it.isNotEmpty() }?.let { ZenPlaylist(preset.id, it) }
        }
        hub.start(config, ZenMusic(playlist(config.focus), playlist(config.rest)))
    }

    fun pause() = hub.pause()

    fun resume() = hub.resume()

    fun skip() = hub.skip()

    fun end() = hub.end()
}
