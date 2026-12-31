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

import android.icu.util.ULocale
import android.os.Build
import android.os.CancellationSignal
import android.service.translation.TranslationService
import android.util.Log
import android.util.SparseArray
import android.view.translation.TranslationCapability
import android.view.translation.TranslationContext
import android.view.translation.TranslationRequest
import android.view.translation.TranslationRequestValue
import android.view.translation.TranslationResponse
import android.view.translation.TranslationResponseValue
import android.view.translation.TranslationSpec
import android.view.translation.ViewTranslationResponse
import androidx.annotation.RequiresApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import java.util.function.Consumer

private const val TAG = "SystemTranslationService"

@RequiresApi(Build.VERSION_CODES.S)
open class SystemTranslationService : TranslationService() {
  private data class LanguagePair(
    val from: Language,
    val to: Language,
  )

  // Views are reused while scrolling: a slow response overtaken by a newer one for the same view
  // would leave the old text on it, so a session's requests have to finish in the order they came.
  private class Session(
    val pair: LanguagePair,
  ) {
    val order = Mutex()
  }

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private val sessions = ConcurrentHashMap<Int, Session>()
  private lateinit var app: TranslatorApplication

  override fun onCreate() {
    super.onCreate()
    app = application as TranslatorApplication
    app.ensureServicesInitialized()
  }

  override fun onCreateTranslationSession(
    translationContext: TranslationContext,
    sessionId: Int,
    callback: Consumer<Boolean>,
  ) {
    val pair = pairFor(translationContext)
    Log.d(TAG, "session $sessionId: ${translationContext.sourceSpec} -> ${translationContext.targetSpec} = $pair")
    pair?.let { sessions[sessionId] = Session(it) }
    callback.accept(pair != null)
  }

  override fun onFinishTranslationSession(sessionId: Int) {
    sessions.remove(sessionId)
  }

  override fun onTranslationRequest(
    request: TranslationRequest,
    sessionId: Int,
    cancellationSignal: CancellationSignal?,
    callback: Consumer<TranslationResponse>,
  ) {
    val session = checkNotNull(sessions[sessionId]) { "request for unknown session $sessionId" }
    Log.d(TAG, "session $sessionId: ${request.translationRequestValues.size} texts, ${request.viewTranslationRequests.size} views")
    // Undispatched, so that requests queue for the lock in arrival order.
    val job =
      scope.launch(start = CoroutineStart.UNDISPATCHED) {
        session.order.withLock { withContext(Dispatchers.IO) { callback.accept(respond(request, session.pair)) } }
      }
    cancellationSignal?.setOnCancelListener { job.cancel() }
  }

  override fun onTranslationCapabilitiesRequest(
    sourceFormat: Int,
    targetFormat: Int,
    callback: Consumer<Set<TranslationCapability>>,
  ) {
    if (sourceFormat != TranslationSpec.DATA_FORMAT_TEXT || targetFormat != TranslationSpec.DATA_FORMAT_TEXT) {
      callback.accept(emptySet())
      return
    }
    val installed = LanguageAvailabilityState.of(app.catalogRepository.catalog.value)
    val capabilities =
      installed.sourceLanguages().flatMap { from ->
        installed.targetLanguages().filter { it != from }.map { to -> onDeviceCapability(textSpec(from), textSpec(to)) }
      }
    callback.accept(capabilities.toSet())
  }

  override fun onDestroy() {
    scope.cancel()
    super.onDestroy()
  }

  private fun pairFor(context: TranslationContext): LanguagePair? {
    val installed = LanguageAvailabilityState.of(app.catalogRepository.catalog.value)
    val from = installed.sourceLanguages().matching(context.sourceSpec.locale) ?: return null
    val to = installed.targetLanguages().matching(context.targetSpec.locale) ?: return null
    return LanguagePair(from, to)
  }

  private suspend fun respond(
    request: TranslationRequest,
    pair: LanguagePair,
  ): TranslationResponse {
    val values = SparseArray<TranslationResponseValue>()
    request.translationRequestValues.forEachIndexed { index, value -> values.put(index, translate(value, pair)) }
    val views = SparseArray<ViewTranslationResponse>()
    request.viewTranslationRequests.forEachIndexed { index, view ->
      val response = ViewTranslationResponse.Builder(view.autofillId)
      view.keys.forEach { key -> response.setValue(key, translate(view.getValue(key), pair)) }
      views.put(index, response.build())
    }
    return TranslationResponse
      .Builder(TranslationResponse.TRANSLATION_STATUS_SUCCESS)
      .setTranslationResponseValues(values)
      .setViewTranslationResponses(views)
      .setFinalResponse(true)
      .build()
  }

  private suspend fun translate(
    value: TranslationRequestValue,
    pair: LanguagePair,
  ): TranslationResponseValue {
    val text = value.text?.toString().orEmpty()
    return when (val result = app.translationCoordinator.translateText(pair.from, pair.to, text)) {
      is TranslationResult.Success ->
        TranslationResponseValue.Builder(TranslationResponseValue.STATUS_SUCCESS).setText(result.result.translated).build()
      is TranslationResult.Error -> {
        Log.e(TAG, "${pair.from} -> ${pair.to} failed: ${result.message}")
        TranslationResponseValue.Builder(TranslationResponseValue.STATUS_ERROR).build()
      }
    }
  }
}

@RequiresApi(Build.VERSION_CODES.S)
private fun textSpec(language: Language): TranslationSpec =
  TranslationSpec(ULocale.forLanguageTag(language.code.replace('_', '-')), TranslationSpec.DATA_FORMAT_TEXT)

@RequiresApi(Build.VERSION_CODES.S)
private fun List<Language>.matching(locale: ULocale): Language? =
  firstOrNull { textSpec(it).locale == locale } ?: firstOrNull { it.code == locale.language }

// The constructor is a system API, absent from the SDK's android.jar.
@RequiresApi(Build.VERSION_CODES.S)
private fun onDeviceCapability(
  source: TranslationSpec,
  target: TranslationSpec,
): TranslationCapability =
  TranslationCapability::class.java
    .getConstructor(
      Int::class.javaPrimitiveType,
      TranslationSpec::class.java,
      TranslationSpec::class.java,
      Boolean::class.javaPrimitiveType,
      Int::class.javaPrimitiveType,
    ).newInstance(TranslationCapability.STATE_ON_DEVICE, source, target, true, 0)
