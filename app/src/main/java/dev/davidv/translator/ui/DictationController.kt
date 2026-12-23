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

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.util.Log
import androidx.annotation.StringRes
import dev.davidv.translator.Language
import dev.davidv.translator.LanguageCatalog
import dev.davidv.translator.R
import dev.davidv.translator.SpokenLanguage
import dev.davidv.translator.localizedName
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import uniffi.bindings.CatalogException
import uniffi.bindings.SpeechTranscription
import uniffi.bindings.speechSampleRate
import uniffi.bindings.transcriptText
import uniffi.translator_asr.PushException
import uniffi.translator_asr.TranscribedWord
import uniffi.translator_asr.TranscriptionError
import uniffi.translator_asr.TranscriptionEvent
import uniffi.translator_asr.TranscriptionListener

private const val TAG = "DictationController"

enum class DictationState { Idle, Listening, Finishing }

fun appendSpoken(
  input: String,
  spoken: String,
): String = if (input.isBlank()) spoken else "${input.trimEnd()} $spoken"

class DictationController(
  private val scope: CoroutineScope,
  private val appContext: Context,
  private val catalog: StateFlow<LanguageCatalog>,
  private val uiEvents: UiEvents,
  private val onText: (String, Language) -> Unit,
) {
  private enum class End { Finish, Cancel }

  // `language` and `committed` belong to the main thread; `end` is how it tells the microphone thread, the only
  // one that touches the transcription, to stop.
  private class Run(
    val typed: String,
    var language: Language?,
  ) {
    var committed = emptyList<TranscribedWord>()

    @Volatile var end: End? = null
  }

  private val _state = MutableStateFlow(DictationState.Idle)
  val state: StateFlow<DictationState> = _state.asStateFlow()

  private var current: Run? = null

  fun start(
    spoken: SpokenLanguage,
    typed: String,
  ) {
    if (current != null) return
    val run = Run(typed, (spoken as? SpokenLanguage.Known)?.language)
    val listener =
      object : TranscriptionListener {
        override fun onEvent(event: TranscriptionEvent) {
          scope.launch(Dispatchers.Main) { if (current === run) handle(run, event) }
        }
      }
    val transcription =
      try {
        catalog.value.startTranscription(spoken, listener)
      } catch (e: CatalogException) {
        Log.e(TAG, "Dictation in $spoken could not start", e)
        toast(R.string.dictation_failed)
        return
      }
    current = run
    _state.value = DictationState.Listening
    // Not the scope: its cancellation would skip the loop's cleanup and leak the microphone.
    Thread({ transcription.use { listen(run, it) } }, "dictation-mic").start()
  }

  fun finish() {
    val run = current ?: return
    if (run.end != null) return
    run.end = End.Finish
    _state.value = DictationState.Finishing
  }

  fun cancel() {
    current?.end = End.Cancel
    current = null
    _state.value = DictationState.Idle
  }

  private fun handle(
    run: Run,
    event: TranscriptionEvent,
  ) {
    when (event) {
      is TranscriptionEvent.LanguageDetected -> {
        Log.d(TAG, "Hearing ${event.languageCode}")
        run.language = catalog.value.languageByCode(event.languageCode)
        run.committed = emptyList()
      }
      is TranscriptionEvent.Committed -> {
        run.committed += event.words
        show(run, run.committed)
      }
      is TranscriptionEvent.Partial -> show(run, run.committed + event.words)
      is TranscriptionEvent.Finished -> settle()
      is TranscriptionEvent.Failed -> {
        Log.e(TAG, "Dictation failed: ${event.error}")
        uiEvents.send(UiEvent.ShowToast(failureMessage(event.error)))
        if (event.error is TranscriptionError.NoModelForLanguage) withdrawGuess(run)
        settle()
      }
    }
  }

  private fun show(
    run: Run,
    words: List<TranscribedWord>,
  ) {
    if (words.isEmpty()) return
    val language = checkNotNull(run.language) { "words arrived before their language" }
    onText(appendSpoken(run.typed, transcriptText(words)), language)
  }

  // Words already shown were heard in a language that turned out not to be the spoken one.
  private fun withdrawGuess(run: Run) {
    val language = run.language ?: return
    onText(run.typed, language)
  }

  private fun settle() {
    current = null
    _state.value = DictationState.Idle
  }

  private fun failureMessage(error: TranscriptionError): String =
    when (error) {
      is TranscriptionError.FellBehind -> appContext.getString(R.string.dictation_too_slow)
      is TranscriptionError.NoModelForLanguage -> {
        val language = error.language?.let(catalog.value::languageByCode)
        if (language == null) {
          appContext.getString(R.string.dictation_unknown_language)
        } else {
          appContext.getString(R.string.dictation_language_not_installed, language.localizedName())
        }
      }
      else -> appContext.getString(R.string.dictation_failed)
    }

  private fun toast(
    @StringRes message: Int,
  ) = uiEvents.send(UiEvent.ShowToast(appContext.getString(message)))

  private fun listen(
    run: Run,
    transcription: SpeechTranscription,
  ) {
    try {
      if (!record(run, transcription)) {
        toast(R.string.dictation_microphone_unavailable)
      }
    } catch (e: PushException) {
      // The listener gets the reason as its last event.
      Log.w(TAG, "Transcription ended before the recording", e)
    }
    when (run.end) {
      End.Cancel -> transcription.cancel()
      End.Finish, null -> transcription.finish()
    }
  }

  // False when the microphone can't be opened or stops delivering, e.g. taken by a call.
  @SuppressLint("MissingPermission")
  private fun record(
    run: Run,
    transcription: SpeechTranscription,
  ): Boolean {
    val sampleRate = speechSampleRate().toInt()
    val minBytes = AudioRecord.getMinBufferSize(sampleRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_FLOAT)
    if (minBytes <= 0) return false
    val recorder =
      AudioRecord(
        MediaRecorder.AudioSource.VOICE_RECOGNITION,
        sampleRate,
        AudioFormat.CHANNEL_IN_MONO,
        AudioFormat.ENCODING_PCM_FLOAT,
        maxOf(minBytes, sampleRate * Float.SIZE_BYTES),
      )
    try {
      if (recorder.state != AudioRecord.STATE_INITIALIZED) return false
      recorder.startRecording()
      if (recorder.recordingState != AudioRecord.RECORDSTATE_RECORDING) return false
      val chunk = FloatArray(sampleRate / 10)
      while (run.end == null) {
        val read = recorder.read(chunk, 0, chunk.size, AudioRecord.READ_BLOCKING)
        if (read < 0) return false
        transcription.push(chunk.asList().subList(0, read))
      }
      return true
    } finally {
      recorder.release()
    }
  }
}
