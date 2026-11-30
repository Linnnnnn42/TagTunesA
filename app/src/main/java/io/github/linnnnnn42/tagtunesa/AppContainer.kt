package io.github.linnnnnn42.tagtunesa

import android.app.Application
import io.github.linnnnnn42.tagtunesa.data.PlayStatsRepository
import io.github.linnnnnn42.tagtunesa.data.SettingsRepository
import io.github.linnnnnn42.tagtunesa.data.TagRepository
import io.github.linnnnnn42.tagtunesa.data.ai.AiTagHelper
import io.github.linnnnnn42.tagtunesa.data.db.AppDatabase
import io.github.linnnnnn42.tagtunesa.data.library.LibraryRepository
import io.github.linnnnnn42.tagtunesa.playback.PlayerController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/** Manual dependency container, one per process. */
class AppContainer(app: Application) {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val database: AppDatabase = AppDatabase.build(app)
    val settings = SettingsRepository(app)
    val library = LibraryRepository(app, database, settings)
    val tags = TagRepository(database)
    val playStats = PlayStatsRepository(database)
    val player = PlayerController(app, settings, appScope)
    val ai = AiTagHelper()
}

class TagTunesApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
