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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.davidv.translator.R
import dev.davidv.translator.StoredSource
import dev.davidv.translator.localizedName
import dev.davidv.translator.ui.DictationState
import dev.davidv.translator.ui.components.KeepScreenOn

class VoicePanelActions(
  val onChoose: (StoredSource) -> Unit,
  val onListen: () -> Unit,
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
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    Status(state, actions)
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
      Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { start() }
      MicrophoneButton(state.dictation, actions)
      Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { end() }
    }
    if (state.languages.isNotEmpty()) Languages(state, actions.onChoose)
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

// A menu would open a window of its own, which takes the focus away from the field being dictated into.
@Composable
private fun Languages(
  state: VoicePanelState,
  onChoose: (StoredSource) -> Unit,
) {
  LazyRow(
    modifier = Modifier.fillMaxWidth(),
    contentPadding = PaddingValues(horizontal = 16.dp),
    horizontalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    item {
      FilterChip(
        selected = state.choice == StoredSource.Auto,
        onClick = { onChoose(StoredSource.Auto) },
        label = { Text(stringResource(R.string.langsel_auto)) },
      )
    }
    items(state.languages, key = { it.code }) { language ->
      val choice = StoredSource.Fixed(language.code)
      FilterChip(selected = state.choice == choice, onClick = { onChoose(choice) }, label = { Text(language.localizedName()) })
    }
  }
}
