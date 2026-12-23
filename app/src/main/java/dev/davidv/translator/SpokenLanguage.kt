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

sealed interface SpokenLanguage {
  data class Known(
    val language: Language,
  ) : SpokenLanguage

  data class Detect(
    val first: Language,
    val others: List<Language>,
  ) : SpokenLanguage
}

// Null when no speech model that could be needed is installed. On Auto the current source goes
// first, to settle ties between languages that sound the same.
fun spokenLanguage(
  source: Language,
  isAutoSource: Boolean,
  canListenTo: List<Language>,
): SpokenLanguage? {
  if (!isAutoSource) return SpokenLanguage.Known(source).takeIf { source in canListenTo }
  val ordered = canListenTo.sortedByDescending { it == source }
  return ordered.firstOrNull()?.let { SpokenLanguage.Detect(it, ordered.drop(1)) }
}
