package dev.davidv.translator.voiceInput

import org.junit.Assert.assertEquals
import org.junit.Test

class FieldEditTest {
  @Test
  fun `unfinished words are only composed`() {
    assertEquals(FieldEdit(delete = "", commit = "", compose = " a rain"), fieldEdit(inserted = "", committed = "", heard = " a rain"))
  }

  @Test
  fun `only newly final words are committed`() {
    assertEquals(
      FieldEdit(delete = "", commit = " Two.", compose = " three"),
      fieldEdit(inserted = "One.", committed = "One. Two.", heard = "One. Two. three"),
    )
  }

  @Test
  fun `another language replaces the words already committed`() {
    assertEquals(FieldEdit(delete = "On.", commit = "", compose = "un"), fieldEdit(inserted = "On.", committed = "", heard = "un"))
  }
}
