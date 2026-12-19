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

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.IBinder
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class AidlTranslationServiceInstrumentedTest {
  private sealed interface Reply {
    data class Result(
      val text: String,
    ) : Reply

    data class Error(
      val type: Byte,
      val language: String?,
      val message: String?,
    ) : Reply
  }

  private val context = InstrumentationRegistry.getInstrumentation().targetContext
  private val bound = ArrayBlockingQueue<ITranslationService>(1)
  private val connection =
    object : ServiceConnection {
      override fun onServiceConnected(
        name: ComponentName?,
        service: IBinder,
      ) {
        bound.put(ITranslationService.Stub.asInterface(service))
      }

      override fun onServiceDisconnected(name: ComponentName?) {}
    }

  private lateinit var service: ITranslationService

  @Before
  fun setUp() {
    TestUtils.setupLanguagesForApp()
    // The application built its catalog before the model files above were copied in.
    (context.applicationContext as TranslatorApplication).run {
      ensureServicesInitialized()
      catalogRepository.refresh()
    }
    val intent = Intent("dev.davidv.translator.ITranslationService").setPackage(context.packageName)
    assertTrue(context.bindService(intent, connection, Context.BIND_AUTO_CREATE))
    service = bound.poll(10, TimeUnit.SECONDS) ?: throw AssertionError("service did not bind")
  }

  @After
  fun tearDown() {
    context.unbindService(connection)
  }

  private fun call(request: (ITranslationCallback) -> Unit): Reply {
    val replies = ArrayBlockingQueue<Reply>(1)
    request(
      object : ITranslationCallback.Stub() {
        override fun onTranslationResult(translatedText: String) {
          replies.put(Reply.Result(translatedText))
        }

        override fun onTranslationError(error: TranslationError) {
          replies.put(Reply.Error(error.type, error.language, error.message))
        }
      },
    )
    return replies.poll(30, TimeUnit.SECONDS) ?: throw AssertionError("no reply")
  }

  @Test
  fun translateHtmlKeepsMarkupAndOptedOutSpans() {
    val html =
      """<p>El <b>gato</b> negro de mi abuela duerme todas las tardes en <a href="https://example.com/gato">la casa</a> """ +
        """y nunca quiere salir al jardín cuando llueve, según <span translate="no">nostr:npub1gato</span>.</p>"""

    val reply = call { service.translateHtml(html, "", "en", it) }

    val translated = (reply as? Reply.Result)?.text ?: throw AssertionError("expected a result, got $reply")
    assertTrue(translated, translated.startsWith("<p>") && translated.endsWith("</p>"))
    assertTrue(translated, translated.contains("<b>"))
    assertTrue(translated, translated.contains("""<a href="https://example.com/gato">"""))
    assertTrue(translated, translated.contains("""<span translate="no">nostr:npub1gato</span>"""))
    assertTrue(translated, translated.contains("cat", ignoreCase = true))
    assertFalse(translated, translated.contains("gato</b>"))
  }

  @Test
  fun plainTranslateStillDetectsSource() {
    val text = "El gato negro de mi abuela duerme todas las tardes en la casa y nunca quiere salir al jardín cuando llueve."

    val reply = call { service.translate(text, "", "en", it) }

    val translated = (reply as? Reply.Result)?.text ?: throw AssertionError("expected a result, got $reply")
    assertTrue(translated, translated.contains("cat", ignoreCase = true))
  }

  @Test
  fun translateHtmlReportsUndetectableSource() {
    val reply = call { service.translateHtml("""<p><span translate="no">nostr:npub1gato</span></p>""", "", "en", it) }

    val error = reply as? Reply.Error ?: throw AssertionError("expected an error, got $reply")
    assertEquals(ErrorType.COULD_NOT_DETECT_LANGUAGE, error.type)
  }
}
