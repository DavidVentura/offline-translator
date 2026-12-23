package dev.davidv.translator.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class AppendSpokenTest {
  @Test
  fun speechIntoAnEmptyFieldStandsAlone() {
    assertEquals("Hello.", appendSpoken(" \n", "Hello."))
  }

  @Test
  fun speechFollowsTypedTextAfterOneSpace() {
    assertEquals("Typed Hello.", appendSpoken("Typed  ", "Hello."))
  }
}
