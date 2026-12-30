package io.github.linnnnnn42.tagtunesa.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.linnnnnn42.tagtunesa.AppContainer
import io.github.linnnnnn42.tagtunesa.data.ZenStartPage
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.domain.XiaohanChart
import io.github.linnnnnn42.tagtunesa.domain.ZenClockMode
import io.github.linnnnnn42.tagtunesa.domain.ZenDisplay
import io.github.linnnnnn42.tagtunesa.domain.ZenFlow
import io.github.linnnnnn42.tagtunesa.domain.ZenMusicChoice
import io.github.linnnnnn42.tagtunesa.domain.ZenPhase
import io.github.linnnnnn42.tagtunesa.domain.ZenPhaseBlock
import io.github.linnnnnn42.tagtunesa.domain.ZenStyle
import io.github.linnnnnn42.tagtunesa.domain.choice
import io.github.linnnnnn42.tagtunesa.playback.ZenMusic
import io.github.linnnnnn42.tagtunesa.playback.ZenPick
import io.github.linnnnnn42.tagtunesa.playback.ZenPlaylist
import io.github.linnnnnn42.tagtunesa.playback.ZenPreset
import io.github.linnnnnn42.tagtunesa.playback.ZenState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Zen mode's page: its setup, kept as it is left, and the running session. */
class ZenViewModel(container: AppContainer) : ViewModel() {
    private val settings = container.settings
    private val hub = container.zen

    /** The setup as edited; null until it is loaded. Edits show at once and are saved behind. */
    private val _flow = MutableStateFlow<ZenFlow?>(null)
    val flow: StateFlow<ZenFlow?> = _flow.asStateFlow()

    /** How the running session's page looks; null until it is loaded. Saved behind, like the setup. */
    private val _display = MutableStateFlow<ZenDisplay?>(null)
    val display: StateFlow<ZenDisplay?> = _display.asStateFlow()

    /** How long Zen mode has run in all, in milliseconds; 0 until it is loaded. */
    val totalMs: StateFlow<Long> = settings.zenTotalMs.stateIn(viewModelScope, SharingStarted.Eagerly, 0L)

    /** The running session, null when none runs. */
    val state: StateFlow<ZenState?> = hub.state

    /** The last session was stopped by the system (its process killed): told once, on opening. */
    private val _interrupted = MutableStateFlow(false)
    val interrupted: StateFlow<Boolean> = _interrupted.asStateFlow()

    init {
        viewModelScope.launch { load() }
        // Or the next edit here would undo what came from a backup.
        viewModelScope.launch { settings.replaced.collect { load() } }
        viewModelScope.launch { if (hub.takeInterrupted()) _interrupted.value = true }
    }

    private suspend fun load() {
        _flow.value = settings.zenFlow.first()
        _display.value = settings.zenDisplay.first()
    }

    fun interruptedShown() {
        _interrupted.value = false
    }

    fun update(transform: (ZenFlow) -> ZenFlow) {
        val current = _flow.value ?: return
        val next = transform(current)
        if (next == current) return
        _flow.value = next
        viewModelScope.launch { settings.setZenFlow(next) }
    }

    fun setStyle(style: ZenStyle) = updateDisplay { it.copy(style = style) }

    fun setClock(clock: ZenClockMode) = updateDisplay { it.copy(clock = clock) }

    fun setChart(chart: XiaohanChart) = updateDisplay { it.copy(chart = chart) }

    fun setKeepScreenOn(value: Boolean) = updateDisplay { it.copy(keepScreenOn = value) }

    private fun updateDisplay(transform: (ZenDisplay) -> ZenDisplay) {
        val current = _display.value ?: return
        val next = transform(current)
        if (next == current) return
        _display.value = next
        viewModelScope.launch { settings.setZenDisplay(next) }
    }

    /**
     * Starts a session with each phase block's songs as [presets] give them now: in the app's sort order
     * (shuffled when that is the order). It waits for them to be read if the flow needs them.
     */
    fun start(presets: StateFlow<List<PresetCard>?>) {
        val flow = _flow.value ?: return
        viewModelScope.launch { hub.start(flow, flow.music(presets.first { flow.isReady(it) }.orEmpty())) }
    }

    /**
     * Changes the music of [phase], the one the running session is in, to [choice], in this session
     * only: the setup stays as it is.
     */
    fun changeMusic(phase: ZenPhase, choice: ZenMusicChoice, presets: List<PresetCard>) {
        // A preset gone since it was shown: nothing to change to.
        hub.changeMusic(phase, choice.pick(presets) ?: return)
    }

    fun pause() = hub.pause()

    fun resume() = hub.resume()

    fun skip() = hub.skip()

    fun end() = hub.end()
}

/**
 * Whether it can be told what the phases play, with [presets] null until they are read: before that, a preset
 * chosen for one would look as if it had been deleted.
 */
internal fun ZenFlow.isReady(presets: List<PresetCard>?): Boolean =
    presets != null || blocks.none { it is ZenPhaseBlock && it.stage.music && it.stage.presetId != null }

/**
 * Whether the full player opens for a session started now, rather than Zen mode's page: when that is chosen and the
 * player has a song to show. That is [song], the one in it, or, with nothing in it ([isEmpty]), one of the first
 * preset in this flow: its songs are put in an empty player right at the start, see
 * [io.github.linnnnnn42.tagtunesa.playback.ZenEngine]. With [presets] null, not read yet, it can't be told.
 */
internal fun ZenFlow.opensPlayer(page: ZenStartPage, song: Song?, isEmpty: Boolean, presets: List<PresetCard>?): Boolean {
    if (page != ZenStartPage.Player) return false
    if (song != null || !isEmpty) return song != null
    val music = music(presets.orEmpty())
    return blocks.any { music.of(it.id) != null }
}

/**
 * What each phase block plays, with the songs [presets] have now. One whose preset is gone keeps what
 * plays; one whose preset has no songs is quiet.
 */
internal fun ZenFlow.music(presets: List<PresetCard>): ZenMusic {
    val ids = presets.map { it.id }
    return ZenMusic(
        blocks.filterIsInstance<ZenPhaseBlock>()
            .associate { it.id to (it.stage.choice(ids).pick(presets) ?: ZenPick.Keep) },
    )
}

/** What a session does for the choice, with the songs its preset has now; null when that isn't among [presets]. */
internal fun ZenMusicChoice.pick(presets: List<PresetCard>): ZenPick? = when (this) {
    ZenMusicChoice.Keep -> ZenPick.Keep
    ZenMusicChoice.None -> ZenPick.None
    is ZenMusicChoice.Preset -> presets.firstOrNull { it.id == id }?.let { ZenPlaylist(ZenPreset(it.id, it.name), it.songs) }
}
