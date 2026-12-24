package dev.davidv.translator

import android.icu.util.ULocale
import android.util.Log
import android.view.translation.TranslationContext
import android.view.translation.TranslationManager
import android.view.translation.TranslationRequest
import android.view.translation.TranslationRequestValue
import android.view.translation.TranslationResponse
import android.view.translation.TranslationSpec
import android.view.translation.Translator
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
@SdkSuppress(minSdkVersion = 31)
class SystemTranslationProviderTest {
  @Test
  fun translatesThroughThePlatformApi() {
    val context = InstrumentationRegistry.getInstrumentation().targetContext
    val manager = context.getSystemService(TranslationManager::class.java)
    assumeTrue("this build has no translation provider configured", manager != null)
    val text = TranslationSpec.DATA_FORMAT_TEXT
    val capabilities = manager.getOnDeviceTranslationCapabilities(text, text)
    Log.i("ProviderTest", "${capabilities.size} capabilities")
    val toEnglish = capabilities.first { it.sourceSpec.locale.language == "es" && it.targetSpec.locale == ULocale.ENGLISH }

    val translator = CompletableFuture<Translator>()
    manager.createOnDeviceTranslator(
      TranslationContext.Builder(toEnglish.sourceSpec, toEnglish.targetSpec).build(),
      Runnable::run,
      translator::complete,
    )
    val response = CompletableFuture<TranslationResponse>()
    val request =
      TranslationRequest
        .Builder()
        .setTranslationRequestValues(listOf(TranslationRequestValue.forText("Hola, ¿cómo estás?")))
        .build()
    val session = checkNotNull(translator.get(20, TimeUnit.SECONDS)) { "session refused" }
    session.translate(request, null, Runnable::run, response::complete)
    val result = response.get(30, TimeUnit.SECONDS)
    session.destroy()

    assertEquals(TranslationResponse.TRANSLATION_STATUS_SUCCESS, result.translationStatus)
    val translated = result.translationResponseValues[0].text
    Log.i("ProviderTest", "${toEnglish.sourceSpec.locale} -> en: $translated")
    assertTrue(!translated.isNullOrBlank())
  }
}
