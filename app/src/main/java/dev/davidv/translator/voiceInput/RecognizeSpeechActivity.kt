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
import android.content.Intent
import android.os.Bundle
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.davidv.translator.ListenUntil
import dev.davidv.translator.MainActivity
import dev.davidv.translator.R
import dev.davidv.translator.StoredSource
import dev.davidv.translator.Transcript
import dev.davidv.translator.TranslatorApplication
import dev.davidv.translator.requestedSpeechLocale
import dev.davidv.translator.ui.theme.TranslatorTheme
import uniffi.bindings.transcriptText

fun manageLanguagesIntent(context: Context): Intent =
  Intent(context, MainActivity::class.java)
    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
    .putExtra(MainActivity.EXTRA_OPEN_LANGUAGE_MANAGER, true)

class RecognizeSpeechActivity : ComponentActivity() {
  private lateinit var panel: VoicePanelController
  private var heard by mutableStateOf("")

  private val requestMicrophone =
    registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
      if (granted) {
        panel.listen()
      } else {
        Toast.makeText(this, getString(R.string.dictation_needs_microphone), Toast.LENGTH_LONG).show()
      }
    }

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    val app = application as TranslatorApplication
    app.ensureServicesInitialized()
    panel =
      VoicePanelController(
        context = this,
        catalog = app.catalogRepository.catalog,
        until = ListenUntil.SpeakerPauses,
        onHeard = { heard = transcriptText(it.words) },
        onDone = ::answer,
        onWithdrawn = { heard = "" },
      )
    panel.listenFor(intent.requestedSpeechLocale())
    if (savedInstanceState == null && panel.state.value.notice?.problem == VoicePanelProblem.NoMicrophoneAccess) {
      requestMicrophone.launch(Manifest.permission.RECORD_AUDIO)
    }

    val prompt = intent.getStringExtra(RecognizerIntent.EXTRA_PROMPT)
    val actions =
      VoicePanelActions(
        onChoose = { choice: StoredSource ->
          heard = ""
          panel.listenFor(choice)
        },
        onListen = {
          heard = ""
          panel.listen()
        },
        onToggleLanguages = panel::toggleLanguages,
        onFinish = panel::finish,
        onAllowMicrophone = { requestMicrophone.launch(Manifest.permission.RECORD_AUDIO) },
        onManageLanguages = {
          startActivity(manageLanguagesIntent(this))
          finish()
        },
      )
    setContent {
      TranslatorTheme {
        val state by panel.state.collectAsStateWithLifecycle()
        Box(
          modifier =
            Modifier
              .fillMaxSize()
              .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.4f))
              .clickable(remember { MutableInteractionSource() }, indication = null, onClick = ::finish),
          contentAlignment = Alignment.BottomCenter,
        ) {
          Surface(
            modifier =
              Modifier
                .widthIn(max = 560.dp)
                .fillMaxWidth()
                .clickable(remember { MutableInteractionSource() }, indication = null, onClick = {}),
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
          ) {
            Column(Modifier.navigationBarsPadding().padding(top = 16.dp)) {
              Text(
                text = heard.ifEmpty { prompt.orEmpty() },
                style = MaterialTheme.typography.titleLarge,
                modifier =
                  Modifier
                    .fillMaxWidth()
                    .heightIn(min = 64.dp, max = 240.dp)
                    .verticalScroll(rememberScrollState(), reverseScrolling = true)
                    .padding(horizontal = 24.dp),
              )
              VoicePanel(state, actions)
            }
          }
        }
      }
    }
  }

  override fun onStop() {
    panel.stop()
    super.onStop()
  }

  private fun answer(transcript: Transcript) {
    val results = arrayListOf(transcriptText(transcript.words))
    setResult(RESULT_OK, Intent().putStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS, results))
    finish()
  }
}

// A keyboard can't ask for a permission itself.
class MicrophonePermissionActivity : ComponentActivity() {
  private val request =
    registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
      if (!granted) Toast.makeText(this, getString(R.string.dictation_needs_microphone), Toast.LENGTH_LONG).show()
      finish()
    }

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    if (savedInstanceState == null) request.launch(Manifest.permission.RECORD_AUDIO)
  }
}
