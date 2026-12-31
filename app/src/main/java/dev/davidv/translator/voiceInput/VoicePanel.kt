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

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.davidv.translator.R
import dev.davidv.translator.StoredSource
import dev.davidv.translator.localizedName
import dev.davidv.translator.ui.DictationState
import dev.davidv.translator.ui.components.KeepScreenOn
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.milliseconds

// Both bodies share it so that opening the languages doesn't resize the keyboard under the app.
private val BODY_HEIGHT = 144.dp

private val REPEAT_INTERVAL = 50.milliseconds

class VoicePanelActions(
  val onChoose: (StoredSource) -> Unit,
  val onListen: () -> Unit,
  val onToggleLanguages: () -> Unit,
  val onFinish: () -> Unit,
  val onAllowMicrophone: () -> Unit,
  val onManageLanguages: () -> Unit,
)

@Composable
fun VoicePanel(
  state: VoicePanelState,
  actions: VoicePanelActions,
  modifier: Modifier = Modifier,
  start: @Composable () -> Unit = {},
  end: @Composable () -> Unit = {},
) {
  KeepScreenOn(state.dictation == DictationState.Listening)
  Column(
    modifier = modifier.fillMaxWidth().padding(vertical = 12.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(4.dp),
  ) {
    if (state.languages.isNotEmpty()) LanguageButton(state, actions.onToggleLanguages)
    when (state.body) {
      VoicePanelBody.Languages -> Languages(state, actions.onChoose)
      VoicePanelBody.Microphone ->
        Column(
          modifier = Modifier.fillMaxWidth().heightIn(min = BODY_HEIGHT),
          verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          Status(state, actions)
          Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { start() }
            MicrophoneButton(state.dictation, actions)
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { end() }
          }
        }
    }
  }
}

@Composable
fun VoicePanelIconButton(
  @DrawableRes icon: Int,
  @StringRes description: Int,
  onClick: () -> Unit,
) {
  IconButton(onClick = onClick, modifier = Modifier.size(56.dp)) {
    Icon(painterResource(icon), contentDescription = stringResource(description))
  }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun VoicePanelRepeatingButton(
  @DrawableRes icon: Int,
  @StringRes description: Int,
  onPress: () -> Unit,
) {
  val interactions = remember { MutableInteractionSource() }
  val pressed by interactions.collectIsPressedAsState()
  var held by remember { mutableStateOf(false) }
  LaunchedEffect(pressed) { if (!pressed) held = false }
  LaunchedEffect(held) {
    while (held) {
      onPress()
      delay(REPEAT_INTERVAL)
    }
  }
  Box(
    modifier =
      Modifier
        .size(56.dp)
        .clip(CircleShape)
        .combinedClickable(
          interactionSource = interactions,
          indication = LocalIndication.current,
          role = Role.Button,
          onLongClick = { held = true },
          onClick = onPress,
        ),
    contentAlignment = Alignment.Center,
  ) {
    Icon(painterResource(icon), contentDescription = stringResource(description))
  }
}

@Composable
private fun Status(
  state: VoicePanelState,
  actions: VoicePanelActions,
) {
  val text =
    when {
      state.notice != null -> state.notice.message
      state.dictation == DictationState.Idle -> stringResource(R.string.dictation_tap_to_speak)
      else -> stringResource(R.string.dictation_listening)
    }
  Column(
    modifier = Modifier.fillMaxWidth().heightIn(min = 32.dp).padding(horizontal = 16.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    Text(
      text,
      style = MaterialTheme.typography.bodyMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      textAlign = TextAlign.Center,
    )
    when (state.notice?.problem) {
      VoicePanelProblem.NoMicrophoneAccess ->
        TextButton(actions.onAllowMicrophone) { Text(stringResource(R.string.dictation_allow_microphone)) }
      VoicePanelProblem.NoLanguage ->
        TextButton(actions.onManageLanguages) { Text(stringResource(R.string.dictation_manage_languages)) }
      VoicePanelProblem.Other, null -> {}
    }
  }
}

@Composable
private fun MicrophoneButton(
  dictation: DictationState,
  actions: VoicePanelActions,
) {
  val modifier = Modifier.size(72.dp)
  when (dictation) {
    DictationState.Idle ->
      FilledIconButton(actions.onListen, modifier) {
        Icon(painterResource(R.drawable.mic), stringResource(R.string.a11y_voice_input), Modifier.size(32.dp))
      }
    DictationState.Listening ->
      FilledIconButton(actions.onFinish, modifier) {
        Icon(painterResource(R.drawable.stop), stringResource(R.string.a11y_voice_input_stop), Modifier.size(32.dp))
      }
    DictationState.Finishing -> Box(modifier, contentAlignment = Alignment.Center) { CircularProgressIndicator() }
  }
}

@Composable
private fun LanguageButton(
  state: VoicePanelState,
  onToggle: () -> Unit,
) {
  val label =
    when (val choice = state.choice) {
      StoredSource.Auto -> stringResource(R.string.langsel_auto)
      is StoredSource.Fixed -> state.languages.first { it.code == choice.code }.localizedName()
      null -> stringResource(R.string.dictation_choose_language)
    }
  val arrow =
    when (state.body) {
      VoicePanelBody.Microphone -> R.drawable.expandmore
      VoicePanelBody.Languages -> R.drawable.expandless
    }
  TextButton(onToggle) {
    Text(label)
    Icon(painterResource(arrow), stringResource(R.string.dictation_choose_language), Modifier.padding(start = 4.dp).size(20.dp))
  }
}

// A menu would open a window of its own, which takes the focus away from the field being dictated into.
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Languages(
  state: VoicePanelState,
  onChoose: (StoredSource) -> Unit,
) {
  FlowRow(
    modifier =
      Modifier
        .fillMaxWidth()
        .height(BODY_HEIGHT)
        .verticalScroll(rememberScrollState())
        .padding(horizontal = 16.dp),
    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
  ) {
    FilterChip(
      selected = state.choice == StoredSource.Auto,
      onClick = { onChoose(StoredSource.Auto) },
      label = { Text(stringResource(R.string.langsel_auto)) },
    )
    state.languages.forEach { language ->
      val choice = StoredSource.Fixed(language.code)
      FilterChip(selected = state.choice == choice, onClick = { onChoose(choice) }, label = { Text(language.localizedName()) })
    }
  }
}
