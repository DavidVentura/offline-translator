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

package dev.davidv.translator.voiceInput

import android.content.Intent
import android.inputmethodservice.InputMethodService
import android.os.Build
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.davidv.translator.ListenUntil
import dev.davidv.translator.R
import dev.davidv.translator.Transcript
import dev.davidv.translator.TranslatorApplication
import dev.davidv.translator.ui.DictationState
import dev.davidv.translator.ui.components.WindowComposeHost
import dev.davidv.translator.ui.theme.TranslatorTheme
import uniffi.bindings.transcriptText

class VoiceKeyboardService : InputMethodService() {
  private lateinit var app: TranslatorApplication
  private lateinit var panel: VoicePanelController
  private var host: WindowComposeHost? = null

  // Separates the words from what the field already held.
  private var separator = ""
  private var inserted = ""

  override fun onCreate() {
    super.onCreate()
    app = application as TranslatorApplication
    app.ensureServicesInitialized()
    panel =
      VoicePanelController(
        context = this,
        catalog = app.catalogRepository.catalog,
        until = ListenUntil.Finished,
        onHeard = ::write,
        onDone = {
          write(it)
          keepWords()
        },
        onWithdrawn = { write(Transcript(languageCode = null)) },
      )
  }

  override fun onCreateInputView(): View {
    host?.dispose()
    val host = WindowComposeHost(this)
    this.host = host
    window.window?.decorView?.let(host::installOn)
    val actions =
      VoicePanelActions(
        onChoose = { choice ->
          app.settingsManager.update { it.copy(voiceKeyboardLanguage = choice) }
          listen()
        },
        onListen = ::listen,
        onToggleLanguages = panel::toggleLanguages,
        onFinish = panel::finish,
        onAllowMicrophone = {
          startActivity(Intent(this, MicrophonePermissionActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        },
        onManageLanguages = { startActivity(manageLanguagesIntent(this)) },
      )
    host.setContent {
      TranslatorTheme {
        val state by panel.state.collectAsStateWithLifecycle()
        Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
          VoicePanel(
            state = state,
            actions = actions,
            modifier = Modifier.windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.Bottom)),
            start = { VoicePanelIconButton(R.drawable.keyboard, R.string.a11y_back_to_keyboard, ::leave) },
            end = { VoicePanelRepeatingButton(R.drawable.backspace, R.string.a11y_delete_backwards, ::deleteBackwards) },
          )
        }
      }
    }
    return host.view
  }

  override fun onStartInputView(
    info: EditorInfo,
    restarting: Boolean,
  ) {
    super.onStartInputView(info, restarting)
    // Fields can restart the input because of the very words being written.
    if (restarting && panel.state.value.dictation != DictationState.Idle) return
    listen()
  }

  override fun onFinishInputView(finishingInput: Boolean) {
    panel.stop()
    keepWords()
    super.onFinishInputView(finishingInput)
  }

  override fun onEvaluateFullscreenMode(): Boolean = false

  override fun onDestroy() {
    panel.stop()
    host?.dispose()
    super.onDestroy()
  }

  private fun listen() {
    panel.stop()
    keepWords()
    val before = currentInputConnection?.getTextBeforeCursor(1, 0)
    separator = if (before.isNullOrEmpty() || before.last().isWhitespace()) "" else " "
    panel.listenFor(app.settingsManager.settings.value.voiceKeyboardLanguage)
  }

  private fun write(transcript: Transcript) {
    val field = currentInputConnection ?: return
    val edit = fieldEdit(inserted, separated(transcriptText(transcript.committed)), separated(transcriptText(transcript.words)))
    field.beginBatchEdit()
    if (edit.delete.isNotEmpty()) deleteWords(field, edit.delete)
    if (edit.commit.isNotEmpty()) field.commitText(edit.commit, 1)
    field.setComposingText(edit.compose, 1)
    field.endBatchEdit()
    inserted = separated(transcriptText(transcript.committed))
  }

  private fun separated(words: String): String = if (words.isEmpty()) "" else separator + words

  private fun deleteWords(
    field: InputConnection,
    words: String,
  ) {
    field.setComposingText("", 1)
    // The user may have moved the cursor or edited the words since.
    if (field.getTextBeforeCursor(words.length, 0)?.toString() == words) field.deleteSurroundingText(words.length, 0)
  }

  private fun keepWords() {
    currentInputConnection?.finishComposingText()
    inserted = ""
  }

  private fun deleteBackwards() {
    panel.stop()
    keepWords()
    sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
  }

  private fun leave() {
    val switched =
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        switchToPreviousInputMethod()
      } else {
        @Suppress("DEPRECATION")
        getSystemService(InputMethodManager::class.java).switchToLastInputMethod(window.window?.attributes?.token)
      }
    if (!switched) getSystemService(InputMethodManager::class.java).showInputMethodPicker()
  }
}
