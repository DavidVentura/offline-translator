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

package dev.davidv.translator.ui

import android.content.Context
import dev.davidv.translator.Language
import dev.davidv.translator.LanguageCatalog
import dev.davidv.translator.ListenUntil
import dev.davidv.translator.SpeechFailure
import dev.davidv.translator.SpeechListening
import dev.davidv.translator.SpeechUpdate
import dev.davidv.translator.SpokenLanguage
import dev.davidv.translator.Transcript
import dev.davidv.translator.message
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import uniffi.bindings.transcriptText

enum class DictationState { Idle, Listening, Finishing }

fun appendSpoken(
  input: String,
  spoken: String,
): String = if (input.isBlank()) spoken else "${input.trimEnd()} $spoken"

class DictationController(
  private val appContext: Context,
  private val catalog: StateFlow<LanguageCatalog>,
  private val uiEvents: UiEvents,
  private val onText: (String, Language) -> Unit,
) {
  private val _state = MutableStateFlow(DictationState.Idle)
  val state: StateFlow<DictationState> = _state.asStateFlow()

  private var current: SpeechListening? = null

  fun start(
    spoken: SpokenLanguage,
    typed: String,
  ) {
    if (current != null) return
    _state.value = DictationState.Listening
    var shownIn: Language? = null
    current =
      SpeechListening(appContext, catalog.value, spoken, ListenUntil.Finished) { update ->
        when (update) {
          SpeechUpdate.MicrophoneOpened, SpeechUpdate.SpeechStarted -> {}
          is SpeechUpdate.Heard -> shownIn = show(typed, update.transcript) ?: shownIn
          SpeechUpdate.MicrophoneClosed -> _state.value = DictationState.Finishing
          is SpeechUpdate.Done -> settle()
          is SpeechUpdate.Failed -> {
            uiEvents.send(UiEvent.ShowToast(update.reason.message(appContext, catalog.value)))
            // Words already shown were heard in a language that turned out not to be the spoken one.
            if (update.reason is SpeechFailure.LanguageNotInstalled) shownIn?.let { onText(typed, it) }
            settle()
          }
        }
      }
  }

  fun finish() {
    current?.finish()
  }

  fun cancel() {
    current?.cancel()
    settle()
  }

  private fun show(
    typed: String,
    transcript: Transcript,
  ): Language? {
    if (transcript.words.isEmpty()) return null
    val language = checkNotNull(transcript.languageCode?.let(catalog.value::languageByCode)) { "words arrived before their language" }
    onText(appendSpoken(typed, transcriptText(transcript.words)), language)
    return language
  }

  private fun settle() {
    current = null
    _state.value = DictationState.Idle
  }
}
