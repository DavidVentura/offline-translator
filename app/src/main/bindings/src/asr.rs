use std::sync::{Arc, Mutex};

use translator::asr::{
    Endpointer, LiveTranscription, PushError, TranscribedWord, TranscriptionListener, Utterance,
};

use crate::uniffi_catalog::{CatalogError, CatalogHandle};

#[uniffi::export]
fn speech_sample_rate() -> u32 {
    translator::asr::SAMPLE_RATE
}

#[uniffi::export]
fn transcript_text(words: Vec<TranscribedWord>) -> String {
    translator::asr::transcript_text(&words)
}

#[derive(uniffi::Object)]
pub struct SpeechTranscription(LiveTranscription);

#[uniffi::export]
impl SpeechTranscription {
    fn push(&self, samples: Vec<f32>) -> Result<(), PushError> {
        self.0.push(&samples)
    }

    fn finish(&self) {
        self.0.finish();
    }

    fn cancel(&self) {
        self.0.cancel();
    }
}

#[derive(uniffi::Object)]
pub struct SpeechEndpointer(Mutex<Endpointer>);

#[uniffi::export]
impl SpeechEndpointer {
    fn hear(&self, samples: Vec<f32>) -> Utterance {
        self.0
            .lock()
            .expect("speech endpointer poisoned")
            .hear(&samples)
    }
}

#[uniffi::export]
impl CatalogHandle {
    fn speech_endpointer(
        &self,
        language_code: String,
    ) -> Result<Arc<SpeechEndpointer>, CatalogError> {
        Ok(Arc::new(SpeechEndpointer(Mutex::new(
            self.session.speech_endpointer(&language_code)?,
        ))))
    }

    fn start_transcription(
        &self,
        language_code: String,
        listener: Arc<dyn TranscriptionListener>,
    ) -> Result<Arc<SpeechTranscription>, CatalogError> {
        Ok(Arc::new(SpeechTranscription(
            self.session.start_transcription(&language_code, listener)?,
        )))
    }

    fn start_transcription_detecting(
        &self,
        first_language_code: String,
        other_language_codes: Vec<String>,
        listener: Arc<dyn TranscriptionListener>,
    ) -> Result<Arc<SpeechTranscription>, CatalogError> {
        Ok(Arc::new(SpeechTranscription(
            self.session.start_transcription_detecting(
                &first_language_code,
                &other_language_codes,
                listener,
            )?,
        )))
    }

    /// Every language served by the speech model of `language_code`, itself included.
    fn speech_model_languages(&self, language_code: String) -> Vec<String> {
        let catalog = &self.session.snapshot().catalog;
        catalog
            .asr_pack_id_for_language(&language_code.into())
            .map(|pack_id| catalog.languages_using_asr_pack(pack_id))
            .unwrap_or_default()
            .into_iter()
            .map(|code| code.as_str().to_string())
            .collect()
    }
}
