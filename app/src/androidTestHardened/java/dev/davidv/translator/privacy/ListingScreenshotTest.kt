// Copyright (C) 2026 Collieglot contributors. GPL-3.0-or-later.
package dev.davidv.translator.privacy

import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.os.Build
import android.os.LocaleList
import android.os.SystemClock
import android.view.WindowManager
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import dev.davidv.translator.MainActivity
import dev.davidv.translator.models.HardenedModels
import dev.davidv.translator.ui.ModelSetupActivity
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Captures deterministic store-listing screenshots of the hardened Collieglot UI using the
 * bundled offline Spanish-to-English model fixture (no network downloads).
 */
@RunWith(AndroidJUnit4::class)
class ListingScreenshotTest {
  @get:Rule
  val composeRule = createEmptyComposeRule()

  private val app: Context = ApplicationProvider.getApplicationContext()
  private val instrumentation = InstrumentationRegistry.getInstrumentation()
  private val device: UiDevice by lazy { UiDevice.getInstance(instrumentation) }
  private val pack = "mozilla-base-memory-es-en"
  private val engine = "slimt-intgemm-alpha-v1"
  private lateinit var models: HardenedModels

  @Before
  fun setUp() {
    if (Build.VERSION.SDK_INT >= 33) {
      app.getSystemService(android.app.LocaleManager::class.java)?.applicationLocales =
        LocaleList.forLanguageTags("en-US")
    }
    models = HardenedModels(app)
    installApprovedFixture()
  }

  @After
  fun tearDown() {
    models.remove(pack)
  }

  private fun installApprovedFixture() {
    if (models.installedPacks().any { it.id == pack }) return
    val assets = instrumentation.context.assets
    val root = File(app.noBackupFilesDir.canonicalFile, "model-imports").apply { mkdirs() }
    val names =
      mapOf(
        "model" to "model.esen.intgemm.alphas.bin",
        "vocabulary" to "vocab.esen.spm",
        "shortlist" to "lex.50.50.esen.s2t.bin",
      )
    val files =
      names.mapValues { (role, name) ->
        File(root, role).also { file ->
          assets.open(name).use { input -> file.outputStream().use { input.copyTo(it) } }
        }
      }
    try {
      models.activate(models.copyLegacy(pack, files) { false }, engine, { action -> action() }, { false })
    } finally {
      files.values.forEach { it.delete() }
    }
    // Give VerifiedCatalogBridge's background sync a moment to project the verified files.
    SystemClock.sleep(1_500)
  }

  private fun string(name: String): String {
    val id = app.resources.getIdentifier(name, "string", app.packageName)
    assertTrue("Missing string resource $name", id != 0)
    return app.getString(id)
  }

  private fun screenshotDir(): File =
    File(app.getExternalFilesDir(null) ?: app.filesDir, "listing-screenshots").apply { mkdirs() }

  private fun capture(filename: String) {
    composeRule.waitForIdle()
    SystemClock.sleep(500)
    val outFile = File(screenshotDir(), filename)
    outFile.delete()
    assertTrue("UiDevice.takeScreenshot failed for $filename", device.takeScreenshot(outFile))
    assertTrue("Screenshot $filename is empty", outFile.length() > 10_000)
    val bitmap = BitmapFactory.decodeFile(outFile.absolutePath)
    assertTrue("Screenshot $filename could not be decoded", bitmap != null && bitmap.width > 0 && bitmap.height > 0)
    bitmap.recycle()
  }

  private fun shareTranslateIntent(): Intent =
    Intent(app, MainActivity::class.java).apply {
      action = Intent.ACTION_SEND
      type = "text/plain"
      putExtra(
        Intent.EXTRA_TEXT,
        "El tren sale a las nueve. Vamos a desayunar antes de ir a la estación.",
      )
    }

  private fun waitForTranslationOutput() {
    val mainScreenDesc = string("a11y_main_screen")
    composeRule.waitUntil(timeoutMillis = 20_000) {
      runCatching {
        composeRule.onAllNodes(hasContentDescription(mainScreenDesc)).fetchSemanticsNodes().isNotEmpty()
      }.getOrDefault(false)
    }
    composeRule.waitUntil(timeoutMillis = 30_000) {
      runCatching {
        composeRule.onAllNodes(hasText("train", substring = true, ignoreCase = true)).fetchSemanticsNodes().isNotEmpty()
      }.getOrDefault(false)
    }
  }

  @Test
  fun captureLightListingScreenshots() {
    // 1. Main translation screen (light) + 5. Settings screen (light)
    ActivityScenario.launch<MainActivity>(shareTranslateIntent()).use {
      waitForTranslationOutput()
      capture("01_translate.png")

      val settingsDesc = string("a11y_settings")
      composeRule.onAllNodesWithContentDescription(settingsDesc).onFirst().performClick()
      composeRule.waitUntil(timeoutMillis = 10_000) {
        runCatching {
          composeRule.onAllNodes(hasText(string("settings_appearance"))).fetchSemanticsNodes().isNotEmpty()
        }.getOrDefault(false)
      }
      capture("05_settings.png")
    }

    // 3. Language manager screen (light)
    val languageManagerIntent =
      Intent(app, MainActivity::class.java).putExtra(MainActivity.EXTRA_OPEN_LANGUAGE_MANAGER, true)
    ActivityScenario.launch<MainActivity>(languageManagerIntent).use {
      composeRule.waitUntil(timeoutMillis = 15_000) {
        runCatching {
          composeRule.onAllNodes(hasText("Spanish", substring = true)).fetchSemanticsNodes().isNotEmpty()
        }.getOrDefault(false)
      }
      capture("03_languages.png")
    }

    // 4. Verified offline model setup screen (light)
    ActivityScenario.launch<ModelSetupActivity>(Intent(app, ModelSetupActivity::class.java)).use { scenario ->
      scenario.onActivity { activity ->
        activity.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
      }
      composeRule.waitUntil(timeoutMillis = 15_000) {
        runCatching {
          composeRule.onAllNodes(hasText("Spanish", substring = true)).fetchSemanticsNodes().isNotEmpty()
        }.getOrDefault(false)
      }
      capture("04_model_setup.png")
    }
  }

  @Test
  fun captureDarkListingScreenshots() {
    // 2. Main translation screen (dark)
    ActivityScenario.launch<MainActivity>(shareTranslateIntent()).use {
      waitForTranslationOutput()
      capture("02_translate_dark.png")
    }
  }
}
