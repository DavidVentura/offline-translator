package dev.davidv.translator

import android.app.Service
import android.content.Intent
import android.os.IBinder
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import uniffi.bindings.CatalogException

class AidlTranslationService : Service() {
  private val tag = this.javaClass.name.substringAfterLast('.')

  private lateinit var settingsManager: SettingsManager
  private lateinit var catalogRepository: CatalogRepository
  private lateinit var translationCoordinator: TranslationCoordinator

  // Callbacks are binder calls into the client; keep them off the main thread.
  private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

  override fun onCreate() {
    super.onCreate()
    val app = application as TranslatorApplication
    app.ensureServicesInitialized()
    settingsManager = app.settingsManager
    catalogRepository = app.catalogRepository
    translationCoordinator = app.translationCoordinator
    Log.d(tag, "onCreate")
  }

  override fun onBind(intent: Intent?): IBinder {
    Log.d(tag, "onBind")
    return binder
  }

  private sealed interface Outcome {
    data class Translated(
      val text: String,
    ) : Outcome

    data class Failed(
      val message: String,
    ) : Outcome
  }

  private val binder =
    object : ITranslationService.Stub() {
      override fun translate(
        textToTranslate: String?,
        fromLanguageStr: String?,
        toLanguageStr: String?,
        callback: ITranslationCallback?,
      ) {
        Log.d(tag, "txt len:${textToTranslate?.length ?: -1}, from:$fromLanguageStr, to:$toLanguageStr, cb = ${callback != null}")
        if (textToTranslate == null || callback == null) {
          Log.w(tag, "translate: textToTranslate or callback is null")
          return
        }
        serve(
          fromLanguageStr,
          toLanguageStr,
          callback,
          detect = { langs -> translationCoordinator.detectLanguageRobust(textToTranslate, null, langs) },
          translate = { from, to ->
            when (val result = translationCoordinator.translateText(from, to, textToTranslate)) {
              is TranslationResult.Success -> {
                Log.d(tag, "translated text: ${result.result.translated}")
                Outcome.Translated(result.result.translated)
              }

              is TranslationResult.Error -> {
                Outcome.Failed(result.message)
              }
            }
          },
        )
      }

      override fun translateHtml(
        html: String?,
        fromLanguageStr: String?,
        toLanguageStr: String?,
        callback: ITranslationCallback?,
      ) {
        Log.d(tag, "html len:${html?.length ?: -1}, from:$fromLanguageStr, to:$toLanguageStr, cb = ${callback != null}")
        if (html == null || callback == null) {
          Log.w(tag, "translateHtml: html or callback is null")
          return
        }
        serve(
          fromLanguageStr,
          toLanguageStr,
          callback,
          detect = { langs -> translationCoordinator.detectHtmlLanguage(html, langs) },
          translate = { from, to ->
            try {
              Outcome.Translated(translationCoordinator.translateHtml(from, to, html))
            } catch (e: CatalogException.MissingAsset) {
              Outcome.Failed("Language pair ${from.code} -> ${to.code} not installed")
            } catch (e: CatalogException.Other) {
              Log.e(tag, "HTML translation failed", e)
              Outcome.Failed("Translation failed: ${e.message}")
            }
          },
        )
      }
    }

  private fun serve(
    fromLanguageStr: String?,
    toLanguageStr: String?,
    callback: ITranslationCallback,
    detect: suspend (List<Language>) -> Language?,
    translate: suspend (Language, Language) -> Outcome,
  ) {
    val catalog = catalogRepository.catalog.value
    val fromLanguage = fromLanguageStr?.takeIf { it.isNotEmpty() }?.let { catalog.languageByCode(it) }
    val toLanguage = toLanguageStr?.takeIf { it.isNotEmpty() }?.let { catalog.languageByCode(it) }

    serviceScope.launch {
      val langs = LanguageAvailabilityState.of(catalog).sourceLanguages()
      val from = fromLanguage ?: detect(langs)
      Log.d(tag, "Detected lang $from")
      if (from == null) {
        Log.d(tag, "Could not detect language")
        val err =
          TranslationError().apply {
            type = ErrorType.COULD_NOT_DETECT_LANGUAGE
            language = null
            message = null
          }
        callback.onTranslationError(err)
        return@launch
      }
      if (!langs.contains(from)) {
        Log.d(tag, "Detected language ${from.displayName} not available")
        val err =
          TranslationError().apply {
            type = ErrorType.DETECTED_BUT_UNAVAILABLE
            language = from.displayName
            message = null
          }
        callback.onTranslationError(err)
        return@launch
      }
      val to = toLanguage ?: catalog.languageByCode(settingsManager.settings.value.defaultTargetLanguageCode)
      if (to == null) {
        val err =
          TranslationError().apply {
            type = ErrorType.UNEXPECTED
            language = null
            message = getString(R.string.aidl_target_unavailable)
          }
        callback.onTranslationError(err)
        return@launch
      }
      when (val outcome = translate(from, to)) {
        is Outcome.Translated -> {
          callback.onTranslationResult(outcome.text)
        }

        is Outcome.Failed -> {
          Log.d(tag, "Translation error: ${outcome.message}")
          val err =
            TranslationError().apply {
              type = ErrorType.UNEXPECTED
              language = null
              message = outcome.message
            }
          callback.onTranslationError(err)
        }
      }
    }
  }

  override fun onStartCommand(
    intent: Intent?,
    flags: Int,
    startId: Int,
  ): Int {
    Log.d(tag, "onStartCommand received, but this service is meant to be bound.")
    return START_NOT_STICKY
  }

  override fun onUnbind(intent: Intent?): Boolean {
    Log.d(tag, "onUnbind")
    return super.onUnbind(intent)
  }

  override fun onDestroy() {
    Log.d(tag, "onDestroy")
    serviceScope.cancel()
    super.onDestroy()
  }
}
