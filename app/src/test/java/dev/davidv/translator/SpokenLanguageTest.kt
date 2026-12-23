package dev.davidv.translator

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SpokenLanguageTest {
  private fun lang(code: String) = Language(code, code, code, Script.LATIN, singleScript(Script.LATIN), code)

  private val en = lang("en")
  private val es = lang("es")
  private val fr = lang("fr")

  @Test
  fun `a chosen source is the only language listened for`() {
    assertEquals(SpokenLanguage.Known(es), spokenLanguage(es, isAutoSource = false, canListenTo = listOf(en, es)))
    assertNull(spokenLanguage(fr, isAutoSource = false, canListenTo = listOf(en, es)))
  }

  @Test
  fun `auto listens for every language with a model, the current source first`() {
    assertEquals(SpokenLanguage.Detect(es, listOf(en, fr)), spokenLanguage(es, isAutoSource = true, canListenTo = listOf(en, es, fr)))
  }

  @Test
  fun `auto works when the current source has no model`() {
    assertEquals(SpokenLanguage.Detect(en, emptyList()), spokenLanguage(fr, isAutoSource = true, canListenTo = listOf(en)))
    assertNull(spokenLanguage(fr, isAutoSource = true, canListenTo = emptyList()))
  }
}
