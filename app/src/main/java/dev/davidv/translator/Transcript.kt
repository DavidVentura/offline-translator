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

import uniffi.translator_asr.TranscribedWord
import uniffi.translator_asr.TranscriptionEvent

data class Transcript(
  val languageCode: String?,
  val committed: List<TranscribedWord> = emptyList(),
  private val open: List<TranscribedWord> = emptyList(),
) {
  val words: List<TranscribedWord> get() = committed + open

  fun after(event: TranscriptionEvent): Transcript =
    when (event) {
      // Words so far were heard in a language that turned out not to be the spoken one.
      is TranscriptionEvent.LanguageDetected -> Transcript(event.languageCode)
      is TranscriptionEvent.Committed -> copy(committed = committed + event.words, open = emptyList())
      is TranscriptionEvent.Partial -> copy(open = event.words)
      is TranscriptionEvent.Finished, is TranscriptionEvent.Failed -> this
    }
}
