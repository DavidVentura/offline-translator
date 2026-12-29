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

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import uniffi.bindings.CatalogException
import uniffi.bindings.SpeechEndpointer
import uniffi.bindings.SpeechTranscription
import uniffi.translator_asr.PushException
import uniffi.translator_asr.TranscriptionError
import uniffi.translator_asr.TranscriptionEvent
import uniffi.translator_asr.TranscriptionListener
import uniffi.translator_asr.Utterance

private const val TAG = "SpeechListening"

enum class ListenUntil { SpeakerPauses, Finished }

sealed interface SpeechFailure {
  data object MicrophoneUnavailable : SpeechFailure

  data object NobodySpoke : SpeechFailure

  data object TooSlow : SpeechFailure

  data class LanguageNotInstalled(
    val languageCode: String?,
  ) : SpeechFailure

  data object Broken : SpeechFailure
}

sealed interface SpeechUpdate {
  data object MicrophoneOpened : SpeechUpdate

  // Only reported when listening until the speaker pauses.
  data object SpeechStarted : SpeechUpdate

  data class Heard(
    val transcript: Transcript,
  ) : SpeechUpdate

  data object MicrophoneClosed : SpeechUpdate

  data class Done(
    val transcript: Transcript,
  ) : SpeechUpdate

  data class Failed(
    val reason: SpeechFailure,
  ) : SpeechUpdate
}

// One stretch of listening. Belongs to the main thread, where every update arrives; Done or Failed is the last
// one, and none follow a cancel.
class SpeechListening(
  private val microphoneContext: Context,
  private val catalog: LanguageCatalog,
  private val spoken: SpokenLanguage,
  private val until: ListenUntil,
  private val onUpdate: (SpeechUpdate) -> Unit,
) {
  private enum class End { Finish, Cancel }

  private val main = Handler(Looper.getMainLooper())
  private var transcript = Transcript((spoken as? SpokenLanguage.Known)?.language?.code)
  private var isActive = true

  // How the main thread tells the microphone thread, the only one that touches the transcription, to stop.
  @Volatile private var end: End? = null

  init {
    Thread(::run, "speech-mic").start()
  }

  fun finish() {
    if (!isActive || end != null) return
    end = End.Finish
    onUpdate(SpeechUpdate.MicrophoneClosed)
  }

  fun cancel() {
    end = End.Cancel
    isActive = false
  }

  private fun onMain(action: () -> Unit) {
    main.post { if (isActive) action() }
  }

  private fun settle(last: SpeechUpdate) {
    cancel()
    onUpdate(last)
  }

  private fun handle(event: TranscriptionEvent) {
    transcript = transcript.after(event)
    when (event) {
      is TranscriptionEvent.LanguageDetected -> Log.d(TAG, "Hearing ${event.languageCode}")
      is TranscriptionEvent.Committed, is TranscriptionEvent.Partial -> onUpdate(SpeechUpdate.Heard(transcript))
      is TranscriptionEvent.Finished -> settle(SpeechUpdate.Done(transcript))
      is TranscriptionEvent.Failed -> {
        Log.e(TAG, "Transcription of $spoken failed: ${event.error}")
        settle(SpeechUpdate.Failed(failure(event.error)))
      }
    }
  }

  private fun failure(error: TranscriptionError): SpeechFailure =
    when (error) {
      is TranscriptionError.FellBehind -> SpeechFailure.TooSlow
      is TranscriptionError.NoModelForLanguage -> SpeechFailure.LanguageNotInstalled(error.language)
      else -> SpeechFailure.Broken
    }

  private fun handle(utterance: Utterance) {
    when (utterance) {
      Utterance.AWAITED -> {}
      Utterance.SPEAKING -> onUpdate(SpeechUpdate.SpeechStarted)
      Utterance.OVER -> finish()
      Utterance.NEVER_STARTED -> settle(SpeechUpdate.Failed(SpeechFailure.NobodySpoke))
    }
  }

  private fun run() {
    val listener =
      object : TranscriptionListener {
        override fun onEvent(event: TranscriptionEvent) = onMain { handle(event) }
      }
    try {
      catalog.startTranscription(spoken, listener).use { transcription ->
        when (until) {
          ListenUntil.SpeakerPauses -> catalog.speechEndpointer(spoken).use { listen(transcription, it) }
          ListenUntil.Finished -> listen(transcription, null)
        }
      }
    } catch (e: CatalogException) {
      Log.e(TAG, "Listening for $spoken could not start", e)
      onMain { settle(SpeechUpdate.Failed(SpeechFailure.Broken)) }
    }
  }

  private fun listen(
    transcription: SpeechTranscription,
    endpointer: SpeechEndpointer?,
  ) {
    var heard = Utterance.AWAITED
    try {
      val recorded =
        recordSpeech(
          context = microphoneContext,
          isListening = { end == null },
          onStarted = { onMain { onUpdate(SpeechUpdate.MicrophoneOpened) } },
        ) { samples ->
          transcription.push(samples)
          val utterance = endpointer?.hear(samples) ?: heard
          if (utterance != heard) {
            heard = utterance
            onMain { handle(utterance) }
          }
        }
      if (!recorded) onMain { settle(SpeechUpdate.Failed(SpeechFailure.MicrophoneUnavailable)) }
    } catch (e: PushException) {
      // The listener gets the reason as its last event.
      Log.w(TAG, "Transcription ended before the recording", e)
    }
    when (end) {
      End.Cancel -> transcription.cancel()
      End.Finish, null -> transcription.finish()
    }
  }
}

fun SpeechFailure.message(
  context: Context,
  catalog: LanguageCatalog,
): String =
  when (this) {
    SpeechFailure.MicrophoneUnavailable -> context.getString(R.string.dictation_microphone_unavailable)
    SpeechFailure.NobodySpoke -> context.getString(R.string.dictation_nothing_heard)
    SpeechFailure.TooSlow -> context.getString(R.string.dictation_too_slow)
    SpeechFailure.Broken -> context.getString(R.string.dictation_failed)
    is SpeechFailure.LanguageNotInstalled -> {
      val language = languageCode?.let(catalog::languageByCode)
      if (language == null) {
        context.getString(R.string.dictation_unknown_language)
      } else {
        context.getString(R.string.dictation_language_not_installed, language.localizedName())
      }
    }
  }
