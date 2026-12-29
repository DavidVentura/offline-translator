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

// What to change in a field so that it holds the words heard. Final words are committed; the rest stay in the
// composing region, which the next edit replaces.
data class FieldEdit(
  val delete: String,
  val commit: String,
  val compose: String,
)

fun fieldEdit(
  inserted: String,
  committed: String,
  heard: String,
): FieldEdit {
  val compose = heard.removePrefix(committed)
  if (committed.startsWith(inserted)) return FieldEdit(delete = "", commit = committed.removePrefix(inserted), compose = compose)
  return FieldEdit(delete = inserted, commit = committed, compose = compose)
}
