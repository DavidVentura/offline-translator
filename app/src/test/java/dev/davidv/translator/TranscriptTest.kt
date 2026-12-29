package dev.davidv.translator

import org.junit.Assert.assertEquals
import org.junit.Test
import uniffi.translator_asr.TranscribedWord
import uniffi.translator_asr.TranscriptionEvent
import uniffi.translator_asr.WordSpacing

class TranscriptTest {
  private fun words(text: String) = text.split(" ").map { TranscribedWord(it, 0f, 0f, WordSpacing.SPACE_BEFORE) }

  private fun heard(vararg events: TranscriptionEvent) = events.fold(Transcript(languageCode = "en"), Transcript::after)

  @Test
  fun `partial words replace each other and follow the committed ones`() {
    val transcript =
      heard(
        TranscriptionEvent.Partial(words("a rain")),
        TranscriptionEvent.Committed(words("a rainbow")),
        TranscriptionEvent.Partial(words("is it")),
        TranscriptionEvent.Partial(words("is a")),
        TranscriptionEvent.Finished,
      )
    assertEquals(words("a rainbow is a"), transcript.words)
  }

  @Test
  fun `another language replaces everything heard so far`() {
    val transcript =
      heard(
        TranscriptionEvent.Committed(words("one")),
        TranscriptionEvent.Partial(words("two")),
        TranscriptionEvent.LanguageDetected("fr"),
        TranscriptionEvent.Partial(words("un")),
      )
    assertEquals(Transcript(languageCode = "fr").after(TranscriptionEvent.Partial(words("un"))), transcript)
  }
}
