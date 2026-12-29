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

package dev.davidv.translator.ui.components

import android.Manifest
import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import dev.davidv.translator.Language
import dev.davidv.translator.R
import dev.davidv.translator.SpokenLanguage
import dev.davidv.translator.TranslatorMessage
import dev.davidv.translator.ui.DictationState
import dev.davidv.translator.ui.appendSpoken

class VoiceInput(
  val spoken: SpokenLanguage?,
  val state: DictationState,
  val onStart: (SpokenLanguage, String) -> Unit,
  val onFinish: () -> Unit,
) {
  companion object {
    val NONE = VoiceInput(spoken = null, DictationState.Idle, { _, _ -> }, {})
  }
}

class VoiceInputButton(
  val listening: Boolean,
  val onClick: () -> Unit,
)

// Null when nothing on the device can listen to the language. The launchers live with the caller
// rather than with whatever renders the voice entry, because an overflow menu disposes its items
// on close and the result would be dropped.
@Composable
fun rememberVoiceInputButton(
  voiceInput: VoiceInput,
  input: String,
  from: Language,
  onMessage: (TranslatorMessage) -> Unit,
): VoiceInputButton? {
  val context = LocalContext.current
  val listening = voiceInput.state != DictationState.Idle
  val otherApp = rememberOtherSpeechApp(input, from, onMessage)

  val requestMicrophone =
    rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
      if (granted) {
        // The model can be gone by the time the permission is granted.
        voiceInput.spoken?.let { voiceInput.onStart(it, input) }
      } else {
        Toast.makeText(context, context.getString(R.string.dictation_needs_microphone), Toast.LENGTH_LONG).show()
      }
    }

  StopListeningWhenGone(voiceInput.onFinish)
  KeepScreenOn(listening)

  if (listening) return VoiceInputButton(listening = true, onClick = voiceInput.onFinish)
  val spoken = voiceInput.spoken ?: return otherApp?.let { VoiceInputButton(listening = false, onClick = it) }
  return VoiceInputButton(listening = false) {
    if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
      voiceInput.onStart(spoken, input)
    } else {
      requestMicrophone.launch(Manifest.permission.RECORD_AUDIO)
    }
  }
}

@Composable
private fun StopListeningWhenGone(onFinish: () -> Unit) {
  val currentOnFinish by rememberUpdatedState(onFinish)
  LifecycleEventEffect(Lifecycle.Event.ON_STOP) { currentOnFinish() }
  DisposableEffect(Unit) {
    onDispose { currentOnFinish() }
  }
}

@Composable
fun KeepScreenOn(enabled: Boolean) {
  val view = LocalView.current
  DisposableEffect(view, enabled) {
    view.keepScreenOn = enabled
    onDispose { view.keepScreenOn = false }
  }
}

@Composable
private fun rememberOtherSpeechApp(
  input: String,
  from: Language,
  onMessage: (TranslatorMessage) -> Unit,
): (() -> Unit)? {
  val context = LocalContext.current
  val otherApp =
    remember {
      context.packageManager
        .queryIntentActivities(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH), PackageManager.MATCH_DEFAULT_ONLY)
        .map { it.activityInfo }
        .firstOrNull { it.packageName != context.packageName }
        ?.let { ComponentName(it.packageName, it.name) }
    }
  if (otherApp == null) {
    return null
  }

  val launcher =
    rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
      if (result.resultCode != Activity.RESULT_OK) {
        return@rememberLauncherForActivityResult
      }
      val spoken =
        result.data
          ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
          ?.firstOrNull()
      if (!spoken.isNullOrBlank()) {
        onMessage(TranslatorMessage.TextInput(appendSpoken(input, spoken)))
      }
    }

  return {
    val intent =
      Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
        component = otherApp
        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        putExtra(RecognizerIntent.EXTRA_LANGUAGE, from.code)
      }
    launcher.launch(intent)
  }
}
