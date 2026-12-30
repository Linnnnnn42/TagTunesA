package io.github.linnnnnn42.tagtunesa.ui.screens

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.linnnnnn42.tagtunesa.ui.theme.TagTunesTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowChoreographer
import java.time.Duration

/** The settings row for the system's battery optimization: its state, and the system's screens it opens. */
@RunWith(AndroidJUnit4::class)
// A sandbox of its own, as CommentsPageTest has.
@Config(qualifiers = "w411dp-h891dp-420dpi", instrumentedPackages = ["io.github.linnnnnn42.tagtunesa.batteryexemption"])
class BatteryExemptionTest {
    init {
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
    }

    private val app = ApplicationProvider.getApplicationContext<Context>()

    private val request = Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS
    private val list = Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS
    private val details = Settings.ACTION_APPLICATION_DETAILS_SETTINGS

    /** What is tried, in order, on a system where opening the screens in [broken] fails that way. */
    private fun tried(exempt: Boolean, broken: Map<String, RuntimeException> = emptyMap()): List<String?> {
        val tried = mutableListOf<String?>()
        val system = object : ContextWrapper(app) {
            override fun startActivity(intent: Intent) {
                tried += intent.action
                broken[intent.action]?.let { throw it }
            }
        }
        system.openFirst(batteryScreens(app.packageName, exempt))
        return tried
    }

    @Test
    fun asksWhenNotExemptAndOpensTheListWhenExempt() {
        assertEquals(listOf(request), tried(exempt = false))
        assertEquals(listOf(list), tried(exempt = true))
        val asking = batteryScreens(app.packageName, exempt = false).first()
        assertEquals("package:${app.packageName}", asking.dataString)
        // Without it the system's dialog closes again without a word.
        val permission = Manifest.permission.REQUEST_IGNORE_BATTERY_OPTIMIZATIONS
        val declared = app.packageManager.getPackageInfo(app.packageName, PackageManager.GET_PERMISSIONS)
        assertTrue(permission in declared.requestedPermissions!!)
    }

    @Test
    fun goesOnToTheNextScreenWhereOneIsMissing() {
        val missing = ActivityNotFoundException()
        val refused = SecurityException()
        assertEquals(listOf(request, list), tried(exempt = false, mapOf(request to missing)))
        assertEquals(listOf(request, list, details), tried(exempt = false, mapOf(request to refused, list to missing)))
        assertEquals(listOf(list, details), tried(exempt = true, mapOf(list to refused)))
        // None at all: no crash.
        assertEquals(listOf(list, details), tried(exempt = true, mapOf(list to missing, details to missing)))
    }

    @Test
    fun theRowFollowsTheSystemWhenTheAppComesBack() {
        val power = shadowOf(app.getSystemService(PowerManager::class.java))
        power.setIgnoringBatteryOptimizations(app.packageName, false)
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()

        fun pass() = repeat(10) {
            Snapshot.sendApplyNotifications()
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
        }

        fun composeIn(view: View): ViewRootForTest? = view as? ViewRootForTest
            ?: (view as? ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { composeIn(g.getChildAt(it)) } }

        fun row(): SemanticsNode {
            fun all(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::all)
            return all(composeIn(activity.window.decorView)!!.semanticsOwner.rootSemanticsNode)
                .single { SemanticsActions.OnClick in it.config }
        }

        fun says() = row().config.getOrNull(SemanticsProperties.Text)!!.last().text

        fun opens(): String? {
            row().config[SemanticsActions.OnClick].action!!()
            return shadowOf(activity).nextStartedActivity.action
        }

        activity.setContent { TagTunesTheme(darkTheme = false) { BatteryExemptionRow() } }
        pass()
        assertTrue(says() != "On")
        assertEquals(request, opens())

        controller.pause()
        power.setIgnoringBatteryOptimizations(app.packageName, true)
        controller.resume()
        pass()
        assertEquals("On", says())
        assertEquals(list, opens())

        controller.pause()
        power.setIgnoringBatteryOptimizations(app.packageName, false)
        controller.resume()
        pass()
        assertEquals(request, opens())
    }
}
