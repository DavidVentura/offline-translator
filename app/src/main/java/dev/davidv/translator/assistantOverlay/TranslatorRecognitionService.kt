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

package dev.davidv.translator.assistantOverlay

import android.Manifest
import android.content.AttributionSource
import android.content.Context
import android.content.ContextParams
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.RemoteException
import android.speech.RecognitionService
import android.speech.RecognitionSupport
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import dev.davidv.translator.LanguageCatalog
import dev.davidv.translator.ListenUntil
import dev.davidv.translator.RequestedSpeech
import dev.davidv.translator.SpeechFailure
import dev.davidv.translator.SpeechListening
import dev.davidv.translator.SpeechUpdate
import dev.davidv.translator.Transcript
import dev.davidv.translator.TranslatorApplication
import dev.davidv.translator.requestedSpeechLocale
import dev.davidv.translator.speechLocale
import uniffi.bindings.transcriptText

private const val TAG = "RecognitionService"

class TranslatorRecognitionService : RecognitionService() {
  private var current: SpeechListening? = null

  override fun onStartListening(
    recognizerIntent: Intent,
    listener: Callback,
  ) {
    val app = application as TranslatorApplication
    if (!app.isUserUnlocked) {
      listener.error(SpeechRecognizer.ERROR_CLIENT)
      return
    }
    if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
      Log.w(TAG, "The app has no microphone access")
      listener.error(SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS)
      return
    }
    // Recording the microphone instead would transcribe something the caller didn't ask for.
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && recognizerIntent.hasExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE)) {
      Log.w(TAG, "Only the microphone can be transcribed")
      listener.error(SpeechRecognizer.ERROR_AUDIO)
      return
    }

    val catalog = catalog()
    val spoken =
      when (val requested = catalog.requestedSpeech(recognizerIntent.requestedSpeechLocale())) {
        is RequestedSpeech.Listen -> requested.spoken
        RequestedSpeech.NotInstalled -> {
          listener.error(languageError(SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE))
          return
        }
        RequestedSpeech.NotSupported -> {
          listener.error(languageError(SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED))
          return
        }
      }

    val wantsPartialResults = recognizerIntent.getBooleanExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
    val microphoneContext =
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) attributedTo(listener.callingAttributionSource) else this
    current =
      SpeechListening(microphoneContext, catalog, spoken, ListenUntil.SpeakerPauses) { update ->
        try {
          tell(listener, update, wantsPartialResults)
        } catch (e: RemoteException) {
          Log.w(TAG, "The app that asked for speech recognition is gone", e)
          current?.cancel()
        }
      }
  }

  override fun onStopListening(listener: Callback) {
    current?.finish()
  }

  override fun onCancel(listener: Callback) {
    current?.cancel()
  }

  override fun onDestroy() {
    current?.cancel()
    super.onDestroy()
  }

  @RequiresApi(Build.VERSION_CODES.TIRAMISU)
  override fun onCheckRecognitionSupport(
    recognizerIntent: Intent,
    supportCallback: SupportCallback,
  ) {
    if (!(application as TranslatorApplication).isUserUnlocked) {
      supportCallback.onError(SpeechRecognizer.ERROR_CANNOT_CHECK_SUPPORT)
      return
    }
    val catalog = catalog()
    if (catalog.requestedSpeech(recognizerIntent.requestedSpeechLocale()) == RequestedSpeech.NotSupported) {
      supportCallback.onError(SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED)
      return
    }
    val installed = catalog.installedSpeechLanguages
    supportCallback.onSupportResult(
      RecognitionSupport
        .Builder()
        .setInstalledOnDeviceLanguages(installed.map { it.speechLocale().toLanguageTag() })
        .setSupportedOnDeviceLanguages((catalog.speechLanguages() - installed.toSet()).map { it.speechLocale().toLanguageTag() })
        .build(),
    )
  }

  private fun catalog(): LanguageCatalog {
    val app = application as TranslatorApplication
    app.ensureServicesInitialized()
    return app.catalogRepository.catalog.value
  }

  // The system then blames the app that asked for the recording, and checks its microphone access too.
  @RequiresApi(Build.VERSION_CODES.S)
  private fun attributedTo(caller: AttributionSource): Context =
    createContext(ContextParams.Builder().setNextAttributionSource(caller).build())

  private fun languageError(error: Int): Int = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) error else SpeechRecognizer.ERROR_CLIENT

  private fun tell(
    client: Callback,
    update: SpeechUpdate,
    wantsPartialResults: Boolean,
  ) {
    when (update) {
      SpeechUpdate.MicrophoneOpened -> client.readyForSpeech(Bundle())
      SpeechUpdate.SpeechStarted -> client.beginningOfSpeech()
      is SpeechUpdate.Heard ->
        if (wantsPartialResults && update.transcript.words.isNotEmpty()) client.partialResults(recognized(update.transcript))
      SpeechUpdate.MicrophoneClosed -> client.endOfSpeech()
      is SpeechUpdate.Done ->
        if (update.transcript.words.isEmpty()) {
          client.error(SpeechRecognizer.ERROR_NO_MATCH)
        } else {
          client.results(recognized(update.transcript))
        }
      is SpeechUpdate.Failed -> client.error(errorCode(update.reason))
    }
  }

  private fun errorCode(reason: SpeechFailure): Int =
    when (reason) {
      SpeechFailure.MicrophoneUnavailable -> SpeechRecognizer.ERROR_AUDIO
      SpeechFailure.NobodySpoke -> SpeechRecognizer.ERROR_SPEECH_TIMEOUT
      is SpeechFailure.LanguageNotInstalled -> languageError(SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE)
      SpeechFailure.TooSlow, SpeechFailure.Broken -> SpeechRecognizer.ERROR_CLIENT
    }

  private fun recognized(transcript: Transcript): Bundle =
    Bundle().apply { putStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION, arrayListOf(transcriptText(transcript.words))) }
}
