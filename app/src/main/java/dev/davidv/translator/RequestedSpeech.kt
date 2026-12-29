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

import android.content.Intent
import android.speech.RecognizerIntent
import java.util.Locale

sealed interface RequestedSpeech {
  data class Listen(
    val spoken: SpokenLanguage,
  ) : RequestedSpeech

  data object NotInstalled : RequestedSpeech

  data object NotSupported : RequestedSpeech
}

// Without a requested language any installed one may be spoken, the device's most likely.
fun requestedSpeech(
  requested: Locale?,
  deviceLocale: Locale,
  installed: List<Language>,
  supported: List<Language>,
): RequestedSpeech {
  if (requested == null) {
    val ordered = installed.sortedByDescending { it.isSpokenIn(deviceLocale) }
    val first = ordered.firstOrNull() ?: return RequestedSpeech.NotInstalled
    return RequestedSpeech.Listen(SpokenLanguage.Detect(first, ordered.drop(1)))
  }
  val language = installed.firstOrNull { it.isSpokenIn(requested) }
  if (language != null) return RequestedSpeech.Listen(SpokenLanguage.Known(language))
  return if (supported.any { it.isSpokenIn(requested) }) RequestedSpeech.NotInstalled else RequestedSpeech.NotSupported
}

fun Language.speechLocale(): Locale = Locale.forLanguageTag(code.replace('_', '-'))

fun Intent.requestedSpeechLocale(): Locale? = getStringExtra(RecognizerIntent.EXTRA_LANGUAGE)?.let(::parseSpeechLocale)

// Apps send both BCP 47 tags and Locale.toString() ones.
fun parseSpeechLocale(tag: String): Locale? = Locale.forLanguageTag(tag.replace('_', '-')).takeIf { it.language.isNotEmpty() }

private fun Language.isSpokenIn(locale: Locale): Boolean = speechLocale().spokenVariant() == locale.spokenVariant()

private data class SpokenVariant(
  val language: String,
  val isTraditionalChinese: Boolean,
)

private fun Locale.spokenVariant(): SpokenVariant {
  // Google's recognizer names Mandarin by its own code.
  val spoken = if (language == "cmn") "zh" else language
  val isTraditional = script == "Hant" || (script.isEmpty() && country in setOf("TW", "HK", "MO"))
  return SpokenVariant(spoken, isTraditionalChinese = spoken == "zh" && isTraditional)
}
