/*
 * Copyright (C) 2024 David V
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 */

package dev.davidv.translator

import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.ViewModelProvider
import dev.davidv.translator.browser.BrowserActivity
import dev.davidv.translator.ui.TranslatorViewModel
import dev.davidv.translator.ui.TranslatorViewModelFactory
import dev.davidv.translator.ui.screens.TranslatorApp
import dev.davidv.translator.ui.theme.TranslatorTheme

class ProcessTextActivity : ComponentActivity() {
  private var textToTranslate: String = ""
  private var launchMode: LaunchMode = LaunchMode.Normal
  private lateinit var viewModel: TranslatorViewModel

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    handleIntent(intent)
    if (isFinishing) return

    val app = application as TranslatorApplication

    viewModel =
      ViewModelProvider(
        this,
        TranslatorViewModelFactory(
          appContext = applicationContext,
          translationCoordinator = app.translationCoordinator,
          settingsManager = app.settingsManager,
          filePathManager = app.filePathManager,
          catalogRepository = app.catalogRepository,
          languageMetadataManager = app.languageMetadataManager,
          initialText = textToTranslate,
          initialLaunchMode = launchMode,
        ),
      )[TranslatorViewModel::class.java]

    setContent {
      TranslatorTheme {
        TranslatorApp(
          viewModel = viewModel,
          onClose = { finish() },
        )
      }
    }
  }

  override fun onDestroy() {
    super.onDestroy()
    Log.i("ProcessTextActivity", "cleaning up")
  }

  override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    handleIntent(intent)
  }

  private fun handleIntent(intent: Intent?) {
    val replyModalIntent = { text: String ->
      Log.i("IntentMessage", "sending response '$text' to intent")
      val respIntent = Intent()
      respIntent.putExtra(Intent.EXTRA_PROCESS_TEXT, text)
      setResult(RESULT_OK, respIntent)
      finish()
    }

    val readonlyMode =
      readonlyLaunchMode((application as TranslatorApplication).settingsManager.settings.value.readonlyPopupSize)

    when (intent?.action) {
      TapToTranslateNotification.ACTION_OPEN_POPUP -> {
        launchMode = readonlyMode
        textToTranslate = ""
      }
      Intent.ACTION_SEND -> handleShare(intent, readonlyMode)
      Intent.ACTION_TRANSLATE -> {
        val isReadonly = intent.getBooleanExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, true)
        Log.i("IntentMessage", "is RO: $isReadonly")
        launchMode = if (isReadonly) readonlyMode else LaunchMode.ReadWriteModal(replyModalIntent)
        val text = intent.getStringExtra(Intent.EXTRA_TEXT)
        textToTranslate = text ?: ""
      }
      Intent.ACTION_PROCESS_TEXT -> {
        val isReadonly = intent.getBooleanExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, true)
        Log.i("IntentMessage", "is RO: $isReadonly")
        launchMode = if (isReadonly) readonlyMode else LaunchMode.ReadWriteModal(replyModalIntent)
        val text =
          if (intent.hasExtra(Intent.EXTRA_PROCESS_TEXT)) {
            intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.toString()
          } else {
            intent.getStringExtra(Intent.EXTRA_TEXT)
          }
        textToTranslate = text ?: ""
      }
    }
  }

  private fun handleShare(
    intent: Intent,
    readonlyMode: LaunchMode,
  ) {
    when (val payload = parseSendIntent(intent)) {
      is SharedText.Plain -> {
        launchMode = readonlyMode
        textToTranslate = payload.text
      }
      is SharedText.WebUrl -> {
        startActivity(Intent(this, BrowserActivity::class.java).putExtra(BrowserActivity.EXTRA_URL, payload.url))
        finish()
      }
      SharedText.UnsupportedDocumentUrl -> {
        Toast.makeText(this, getString(R.string.doc_url_unsupported), Toast.LENGTH_LONG).show()
        finish()
      }
      // A shared .txt file arrives as text/plain too; the document drawer lives in MainActivity,
      // and the read grant has to be passed on explicitly since this activity finishes.
      is SharedPayload.Stream -> {
        startActivity(
          Intent(intent)
            .setClass(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK),
        )
        finish()
      }
      SharedPayload.Empty -> {
        Log.w("ProcessTextActivity", "ACTION_SEND carried neither text nor a stream")
        finish()
      }
    }
  }
}
