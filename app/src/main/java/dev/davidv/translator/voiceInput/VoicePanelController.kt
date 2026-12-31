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

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import dev.davidv.translator.Language
import dev.davidv.translator.LanguageCatalog
import dev.davidv.translator.ListenUntil
import dev.davidv.translator.R
import dev.davidv.translator.RequestedSpeech
import dev.davidv.translator.SpeechFailure
import dev.davidv.translator.SpeechListening
import dev.davidv.translator.SpeechUpdate
import dev.davidv.translator.SpokenLanguage
import dev.davidv.translator.StoredSource
import dev.davidv.translator.Transcript
import dev.davidv.translator.message
import dev.davidv.translator.speechLocale
import dev.davidv.translator.ui.DictationState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.Locale

enum class VoicePanelProblem { NoMicrophoneAccess, NoLanguage, Other }

enum class VoicePanelBody { Microphone, Languages }

data class VoicePanelNotice(
  val problem: VoicePanelProblem,
  val message: String,
)

data class VoicePanelState(
  val languages: List<Language> = emptyList(),
  // Null while the requested language can't be listened to.
  val choice: StoredSource? = StoredSource.Auto,
  val dictation: DictationState = DictationState.Idle,
  val notice: VoicePanelNotice? = null,
  val body: VoicePanelBody = VoicePanelBody.Microphone,
)

class VoicePanelController(
  private val context: Context,
  private val catalog: StateFlow<LanguageCatalog>,
  private val until: ListenUntil,
  private val onHeard: (Transcript) -> Unit,
  private val onDone: (Transcript) -> Unit,
  private val onWithdrawn: () -> Unit,
) {
  private val _state = MutableStateFlow(VoicePanelState())
  val state: StateFlow<VoicePanelState> = _state.asStateFlow()

  private var requested: Locale? = null
  private var current: SpeechListening? = null

  fun listenFor(choice: StoredSource) = listenFor(choice.fixedCode?.let { catalog.value.languageByCode(it) }?.speechLocale())

  fun listenFor(locale: Locale?) {
    requested = locale
    listen()
  }

  fun listen() {
    stop()
    val catalog = catalog.value
    val languages = catalog.installedSpeechLanguages
    val spoken = (catalog.requestedSpeech(requested) as? RequestedSpeech.Listen)?.spoken
    val choice =
      when (spoken) {
        is SpokenLanguage.Known -> StoredSource.Fixed(spoken.language.code)
        is SpokenLanguage.Detect -> StoredSource.Auto
        null -> null
      }
    _state.value = VoicePanelState(languages, choice)
    if (spoken == null) {
      notify(VoicePanelProblem.NoLanguage, missingLanguageMessage(languages))
      return
    }
    if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
      notify(VoicePanelProblem.NoMicrophoneAccess, context.getString(R.string.dictation_needs_microphone))
      return
    }
    show(DictationState.Listening)
    current = SpeechListening(context, catalog, spoken, until, ::handle)
  }

  fun toggleLanguages() =
    _state.update {
      val body =
        when (it.body) {
          VoicePanelBody.Microphone -> VoicePanelBody.Languages
          VoicePanelBody.Languages -> VoicePanelBody.Microphone
        }
      it.copy(body = body)
    }

  fun finish() {
    current?.finish()
  }

  fun stop() {
    current?.cancel()
    current = null
    show(DictationState.Idle)
  }

  private fun handle(update: SpeechUpdate) {
    when (update) {
      SpeechUpdate.MicrophoneOpened, SpeechUpdate.SpeechStarted -> {}
      is SpeechUpdate.Heard -> onHeard(update.transcript)
      SpeechUpdate.MicrophoneClosed -> show(DictationState.Finishing)
      is SpeechUpdate.Done -> {
        stop()
        if (update.transcript.words.isEmpty()) {
          notify(VoicePanelProblem.Other, SpeechFailure.NobodySpoke.message(context, catalog.value))
        } else {
          onDone(update.transcript)
        }
      }
      is SpeechUpdate.Failed -> {
        stop()
        notify(VoicePanelProblem.Other, update.reason.message(context, catalog.value))
        if (update.reason is SpeechFailure.LanguageNotInstalled) onWithdrawn()
      }
    }
  }

  private fun missingLanguageMessage(installed: List<Language>): String {
    val name = requested?.getDisplayLanguage(Locale.getDefault())
    return if (installed.isEmpty() || name == null) {
      context.getString(R.string.dictation_no_language_installed)
    } else {
      context.getString(R.string.dictation_language_not_installed, name)
    }
  }

  private fun show(dictation: DictationState) = _state.update { it.copy(dictation = dictation) }

  private fun notify(
    problem: VoicePanelProblem,
    message: String,
  ) = _state.update { it.copy(notice = VoicePanelNotice(problem, message)) }
}
