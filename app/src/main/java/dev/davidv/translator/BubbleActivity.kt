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

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.lifecycle.ViewModelProvider
import dev.davidv.translator.ui.TranslatorViewModel
import dev.davidv.translator.ui.TranslatorViewModelFactory
import dev.davidv.translator.ui.screens.TranslatorApp
import dev.davidv.translator.ui.theme.TranslatorTheme

// The Quick Translate notification's bubble. The bubble window already floats and resizes, so this
// hosts the full-screen layout rather than the popup, whose sizing assumes a transparent dialog.
class BubbleActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    val app = application as TranslatorApplication

    val viewModel =
      ViewModelProvider(
        this,
        TranslatorViewModelFactory(
          appContext = applicationContext,
          translationCoordinator = app.translationCoordinator,
          settingsManager = app.settingsManager,
          filePathManager = app.filePathManager,
          catalogRepository = app.catalogRepository,
          languageMetadataManager = app.languageMetadataManager,
          initialText = "",
          initialLaunchMode = LaunchMode.Normal,
        ),
      )[TranslatorViewModel::class.java]

    setContent {
      TranslatorTheme {
        MigrationGate(catalogRepository = app.catalogRepository) {
          TranslatorApp(viewModel = viewModel, onClose = { finish() })
        }
      }
    }
  }
}
