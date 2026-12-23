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

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

// At most one run at a time. Call it from the scope's thread only.
internal class TranslationRuns(
  private val scope: CoroutineScope,
) {
  private enum class Kind { Replaceable, Update }

  private var kind = Kind.Replaceable
  private var job: Job? = null
  private var newestUpdate: (suspend () -> Unit)? = null

  // For a change that makes whatever is running worthless.
  fun replace(block: suspend () -> Unit) {
    cancel()
    kind = Kind.Replaceable
    job = scope.launch { block() }
  }

  // For input that keeps changing. A running translation can't be interrupted, so cancelling it on every change
  // would only throw its result away: it finishes, and of the updates that came meanwhile only the newest runs.
  fun update(block: suspend () -> Unit) {
    if (kind == Kind.Update && job?.isActive == true) {
      newestUpdate = block
      return
    }
    cancel()
    kind = Kind.Update
    newestUpdate = block
    job =
      scope.launch {
        while (true) {
          val next = newestUpdate ?: break
          newestUpdate = null
          next()
        }
      }
  }

  fun cancel() {
    job?.cancel()
    newestUpdate = null
  }
}
