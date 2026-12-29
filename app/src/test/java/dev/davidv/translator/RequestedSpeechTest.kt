package dev.davidv.translator

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Locale

class RequestedSpeechTest {
  private fun language(code: String) = Language(code, code, code, Script.LATIN, singleScript(Script.LATIN), code)

  private val en = language("en")
  private val es = language("es")
  private val fr = language("fr")
  private val he = language("he")
  private val zh = language("zh")
  private val zhHant = language("zh_hant")
  private val all = listOf(en, es, fr, he, zh, zhHant)

  private fun request(
    tag: String?,
    installed: List<Language> = all,
  ) = requestedSpeech(tag?.let(::parseSpeechLocale), Locale.forLanguageTag("es-AR"), installed, supported = all)

  private fun known(language: Language) = RequestedSpeech.Listen(SpokenLanguage.Known(language))

  @Test
  fun `the region doesn't matter, however the tag is written`() {
    assertEquals(known(en), request("en-US"))
    assertEquals(known(en), request("en_GB"))
    assertEquals(known(en), request("en"))
    assertEquals(known(he), request("iw-IL"))
  }

  @Test
  fun `chinese is told apart by script or region`() {
    assertEquals(known(zh), request("zh-CN"))
    assertEquals(known(zh), request("zh"))
    assertEquals(known(zh), request("cmn-Hans-CN"))
    assertEquals(known(zhHant), request("zh-TW"))
    assertEquals(known(zhHant), request("zh-Hant"))
    assertEquals(known(zhHant), request("cmn-Hant-TW"))
    assertEquals(known(zh), request("zh-Hans-HK"))
  }

  @Test
  fun `a requested language is never replaced by another one`() {
    assertEquals(RequestedSpeech.NotInstalled, request("fr-FR", installed = listOf(en)))
    assertEquals(RequestedSpeech.NotSupported, request("yue-Hant-HK"))
  }

  @Test
  fun `without a requested language any installed one is heard, the device's first`() {
    assertEquals(RequestedSpeech.Listen(SpokenLanguage.Detect(es, listOf(en, fr))), request(null, installed = listOf(en, es, fr)))
    assertEquals(RequestedSpeech.Listen(SpokenLanguage.Detect(en, listOf(fr))), request(null, installed = listOf(en, fr)))
    assertEquals(RequestedSpeech.NotInstalled, request(null, installed = emptyList()))
  }

  @Test
  fun `a tag without a language requests nothing`() {
    assertNull(parseSpeechLocale(""))
  }
}
