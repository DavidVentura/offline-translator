ASR_FEATURE = "asr"
ASR_ENGINE = "tinyasr"
ASR_VAD_KIND = "asr-vad"
ASR_VAD_PACK_ID = "support-asr-silero-vad"
ASR_VAD_FILENAME = "silero_vad.onnx"
ASR_LID_KIND = "asr-lid"
ASR_LID_PACK_ID = "support-asr-tinylid"
ASR_LID_FILENAME = "tinylid.bin"

TINYASR_COMMIT = "39021c5372df3d311c9968583c60331e03ab097b"
TINYASR_MODELS_URL = f"https://raw.githubusercontent.com/dkaraush/tinyasr/{TINYASR_COMMIT}/models"

# Model file stem -> catalog language code -> the model's own language code.
# Models overlap (English, Bengali); each language is listed under one model only.
TINYASR_MODELS = {
    "am": {"am": "am"},
    "ar": {"ar": "ar"},
    "be": {"be": "be"},
    "bg-sr-hr-bs-sl-mk": {"bg": "bg", "bs": "bs", "hr": "hr", "mk": "mk", "sl": "sl", "sr": "sr"},
    "bn": {"bn": "bn"},
    "el": {"el": "el"},
    "en-es-it-pt": {"es": "es", "it": "it", "pt": "pt"},
    "en-km": {"km": "km"},
    "en-ru-uk": {"en": "en", "ru": "ru", "uk": "uk"},
    "fa": {"fa": "fa"},
    "fr-de": {"de": "de", "fr": "fr"},
    "gu-bn-pa-si-or-as": {"as": "as", "gu": "gu", "or": "or", "pa": "pa", "si": "si"},
    "he": {"he": "he"},
    "hi-mr-ur": {"hi": "hi", "mr": "mr", "ur": "ur"},
    "hu-fi-et": {"et": "et", "fi": "fi", "hu": "hu"},
    "id-ms": {"id": "id", "ms": "ms"},
    "ja": {"ja": "ja"},
    "ka-hy": {"hy": "hy", "ka": "ka"},
    "kk-ky": {"kk": "kk", "ky": "ky"},
    "ko": {"ko": "ko"},
    "ku": {"ku": "ku-Kurmanji"},
    "lt-lv": {"lt": "lt", "lv": "lv"},
    "mn": {"mn": "mn"},
    "my": {"my": "my"},
    "nl-sv-no-da-is-af": {
        "af": "af",
        "da": "da",
        "is": "is",
        "nb": "no-Bokmål",
        "nl": "nl",
        "nn": "no-Nynorsk",
        "no": "no-Bokmål",
        "sv": "sv",
    },
    "pl-cs-sk": {"cs": "cs", "pl": "pl", "sk": "sk"},
    "ro-sq": {"ro": "ro", "sq": "sq"},
    "ta-te-kn-ml": {"kn": "kn", "ml": "ml", "ta": "ta", "te": "te"},
    "tg": {"tg": "tg"},
    "th-lo": {"lo": "lo", "th": "th"},
    "tk": {"tk": "tk"},
    "tr-az": {"az": "az", "tr": "tr"},
    "tt-ba": {"ba": "ba", "tt": "tt"},
    "uz": {"uz": "uz-Latn"},
    "vi": {"vi": "vi"},
    "yue": {"yue": "yue"},
    "zh": {"zh": "zh-Hans", "zh_hant": "zh-Hant"},
}


def add_asr_packs(catalog: dict) -> None:
    languages = catalog["languages"]
    packs = catalog["packs"]

    packs[ASR_VAD_PACK_ID] = {
        "feature": "support",
        "kind": ASR_VAD_KIND,
        "files": [
            {
                "name": ASR_VAD_FILENAME,
                "sizeBytes": 0,
                "installPath": f"bin/asr/{ASR_VAD_FILENAME}",
                "url": f"{TINYASR_MODELS_URL}/{ASR_VAD_FILENAME}.gz",
                "sourcePath": f"{ASR_VAD_FILENAME}.gz",
                "role": "vad",
                "priority": 0,
            }
        ],
        "dependsOn": [],
    }
    packs[ASR_LID_PACK_ID] = {
        "feature": "support",
        "kind": ASR_LID_KIND,
        "files": [
            {
                "name": ASR_LID_FILENAME,
                "sizeBytes": 0,
                "installPath": f"bin/asr/{ASR_LID_FILENAME}",
                "url": f"{TINYASR_MODELS_URL}/{ASR_LID_FILENAME}.gz",
                "sourcePath": f"{ASR_LID_FILENAME}.gz",
                "role": "languageIdentifier",
                "priority": 0,
            }
        ],
        "dependsOn": [],
    }

    for stem, model_languages in TINYASR_MODELS.items():
        pack_id = f"asr-{ASR_ENGINE}-{stem}"
        filename = f"{stem}.tzf"
        packs[pack_id] = {
            "feature": ASR_FEATURE,
            "engine": ASR_ENGINE,
            "languages": dict(model_languages),
            "files": [
                {
                    "name": filename,
                    "sizeBytes": 0,
                    "installPath": f"bin/asr/{ASR_ENGINE}/{filename}",
                    "url": f"{TINYASR_MODELS_URL}/{filename}.gz",
                    "sourcePath": f"{ASR_ENGINE}/{filename}.gz",
                    "role": "model",
                    "priority": 0,
                }
            ],
            "dependsOn": [ASR_VAD_PACK_ID, ASR_LID_PACK_ID],
        }
        for code in model_languages:
            if code not in languages:
                raise ValueError(f"{pack_id}: language {code} is not in the catalog")
            assets = languages[code]["assets"]
            if ASR_FEATURE in assets:
                raise ValueError(f"{pack_id}: language {code} already uses {assets[ASR_FEATURE]}")
            assets[ASR_FEATURE] = pack_id
