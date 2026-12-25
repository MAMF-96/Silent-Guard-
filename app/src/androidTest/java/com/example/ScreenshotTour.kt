package com.example

import android.Manifest
import android.graphics.Bitmap
import android.os.SystemClock
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.io.FileOutputStream
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Walks through the app on a fresh install and saves a screenshot of each screen to
 * <app external files>/screenshots, for the documentation. Run by CI on an emulator.
 */
@RunWith(AndroidJUnit4::class)
class ScreenshotTour {

    @get:Rule
    val compose = createEmptyComposeRule()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app = instrumentation.targetContext
    private val outDir = File(app.getExternalFilesDir(null), "screenshots")
    private var scenario: ActivityScenario<MainActivity>? = null

    @Before
    fun setUp() {
        val ui = instrumentation.uiAutomation
        listOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO, Manifest.permission.POST_NOTIFICATIONS)
            .forEach { runCatching { ui.grantRuntimePermission(app.packageName, it) } }
        outDir.deleteRecursively()
        outDir.mkdirs()
        scenario = ActivityScenario.launch(MainActivity::class.java).also { launched ->
            // The app blocks screenshots (FLAG_SECURE); lift it for this test run only.
            launched.onActivity { it.window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE) }
        }
    }

    @After
    fun tearDown() {
        scenario?.close()
    }

    @Test
    fun tour() {
        // Setup wizard (fresh install)
        if (waitFor("onboarding_screen", 15_000)) {
            for (i in 1..5) {
                shot("01_setup_$i")
                compose.onNodeWithTag("onboarding_next").performClick()
                SystemClock.sleep(600)
            }
        }

        waitFor("nav_item_dashboard", 10_000)
        shot("02_dashboard")

        tab("camera"); shot("03_camera")
        tab("vault"); shot("04_vault")
        tab("settings"); shot("05_settings")

        for ((n, section) in listOf("general", "recording", "triggers", "storage", "security", "duress", "disguise").withIndex()) {
            openSection(section)
            shot("06_settings_${n + 1}_$section")
            back()
        }

        // Illustrated permission guide (Settings > About)
        openSection("about")
        shot("07_about")
        compose.onNodeWithTag("open_permission_guide_button").performScrollTo().performClick()
        waitFor("permission_guide_screen", 5_000)
        shot("08_guide_capture")
        for ((n, label) in listOf(
            R.string.guide_topic_accessibility,
            R.string.guide_topic_battery,
            R.string.guide_topic_banking
        ).withIndex()) {
            compose.onNodeWithText(app.getString(label)).performClick()
            shot("08_guide_${n + 2}_${app.resources.getResourceEntryName(label).removePrefix("guide_topic_")}")
        }
        back()
        back()
        tab("dashboard")
    }

    private fun tab(name: String) {
        compose.onNodeWithTag("nav_item_$name").performClick()
        SystemClock.sleep(800)
    }

    private fun openSection(name: String) {
        waitFor("settings_home", 5_000)
        compose.onNodeWithTag("settings_section_$name").performScrollTo().performClick()
        waitFor("settings_detail_$name", 5_000)
    }

    private fun back() {
        androidx.test.espresso.Espresso.pressBackUnconditionally()
        SystemClock.sleep(600)
    }

    private fun waitFor(tag: String, timeoutMs: Long): Boolean = runCatching {
        compose.waitUntil(timeoutMs) {
            compose.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().isNotEmpty()
        }
    }.isSuccess

    private fun shot(name: String) {
        compose.waitForIdle()
        SystemClock.sleep(1_200)
        val bitmap = instrumentation.uiAutomation.takeScreenshot() ?: return
        FileOutputStream(File(outDir, "$name.png")).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

}
