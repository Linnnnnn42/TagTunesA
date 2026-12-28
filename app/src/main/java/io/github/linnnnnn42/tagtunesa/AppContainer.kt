package io.github.linnnnnn42.tagtunesa

import android.app.Application
import io.github.linnnnnn42.tagtunesa.data.PlayStatsRepository
import io.github.linnnnnn42.tagtunesa.data.PresetRepository
import io.github.linnnnnn42.tagtunesa.data.SettingsRepository
import io.github.linnnnnn42.tagtunesa.data.TagRepository
import io.github.linnnnnn42.tagtunesa.data.ai.AiAutoSuggester
import io.github.linnnnnn42.tagtunesa.data.ai.AiTagHelper
import io.github.linnnnnn42.tagtunesa.data.ai.DeepSeekClient
import io.github.linnnnnn42.tagtunesa.data.ai.SongDisclosure
import io.github.linnnnnn42.tagtunesa.data.backup.BackupRepository
import io.github.linnnnnn42.tagtunesa.data.backup.Backups
import io.github.linnnnnn42.tagtunesa.data.backup.SettingsBackup
import io.github.linnnnnn42.tagtunesa.data.backup.ThisPhone
import io.github.linnnnnn42.tagtunesa.data.db.AppDatabase
import io.github.linnnnnn42.tagtunesa.data.library.FileJobs
import io.github.linnnnnn42.tagtunesa.data.library.LibraryRepository
import io.github.linnnnnn42.tagtunesa.data.library.SongMoves
import io.github.linnnnnn42.tagtunesa.playback.PlayerController
import io.github.linnnnnn42.tagtunesa.playback.ZenHub
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Manual dependency container, one per process. [deepSeek] is only set by tests. */
class AppContainer(app: Application, deepSeek: DeepSeekClient = DeepSeekClient()) {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val database: AppDatabase = AppDatabase.build(app)
    val settings = SettingsRepository(app)
    val library = LibraryRepository(app, database, settings)
    val tags = TagRepository(database)
    val presets = PresetRepository(database)
    val playStats = PlayStatsRepository(database)
    val player = PlayerController(app, settings, appScope)
    val zen = ZenHub(app, settings, appScope)
    val ai = AiTagHelper(
        disclosure = {
            val open = tags.songIdsOpenToTagi()
            SongDisclosure(settings.current().ai.hiddenFields) { it !in open }
        },
        client = deepSeek,
    )
    val fileJobs = FileJobs()
    val songMoves = SongMoves(appScope, fileJobs)
    val backups = Backups(
        appScope,
        BackupRepository(database, SettingsBackup(settings, ThisPhone(app))),
        library,
        fileJobs,
        app.contentResolver,
    )

    init {
        appScope.launch {
            library.renumbered.collect { if (!zen.renumber(it)) player.renumber(it) }
        }
        appScope.launch {
            library.trashed.collect {
                zen.removeDeleted(it)
                player.removeDeleted(it)
            }
        }
    }

    /** Started by the UI the first time it is needed. */
    val aiAutoSuggester: AiAutoSuggester by lazy {
        AiAutoSuggester(appScope, settings, tags, database.aiSuggestionDao(), ai, library.songs, player.state)
    }
}

class TagTunesApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
