import sys
import time

import catalog_asr
import catalog_base
import catalog_doc_detect
import catalog_mirror
import catalog_ppocr
import catalog_tinytranslate
import catalog_tts


ADBLOCK_PACK_KIND = "adblock"

ADBLOCK_LISTS = {
    "easylist": {
        "url": "https://easylist.to/easylist/easylist.txt",
        "filename": "easylist.txt",
        "description": "EasyList — primary advertising filter list.",
    },
    "easyprivacy": {
        "url": "https://easylist.to/easylist/easyprivacy.txt",
        "filename": "easyprivacy.txt",
        "description": "EasyPrivacy — tracking and analytics filter list.",
    },
    "fanboy-annoyance": {
        "url": "https://easylist.to/easylist/fanboy-annoyance.txt",
        "filename": "fanboy-annoyance.txt",
        "description": "Fanboy's Annoyances — cookie banners, social widgets, sticky video.",
    },
    "ublock-filters": {
        "url": "https://ublockorigin.github.io/uAssets/filters/filters.txt",
        "filename": "ublock-filters.txt",
        "description": "uBlock Origin filters — cosmetic supplement to EasyList.",
    },
    "ublock-unbreak": {
        "url": "https://ublockorigin.github.io/uAssets/filters/unbreak.txt",
        "filename": "ublock-unbreak.txt",
        "description": "uBlock Origin unbreak — exceptions to fix sites broken by other lists.",
    },
    "adguard-mobile": {
        "url": "https://filters.adtidy.org/extension/ublock/filters/11.txt",
        "filename": "adguard-mobile.txt",
        "description": "AdGuard Mobile Ads — mobile-specific ad slots and tracker patterns.",
    },
}


def add_adblock_packs(catalog: dict) -> None:
    for list_id, info in sorted(ADBLOCK_LISTS.items()):
        catalog["packs"][f"support-adblock-{list_id}"] = {
            "feature": "support",
            "kind": ADBLOCK_PACK_KIND,
            "files": [
                {
                    "name": info["filename"],
                    "sizeBytes": 0,
                    "installPath": f"adblock/{info['filename']}",
                    "url": info["url"],
                    "role": "filterList",
                    "priority": 0,
                }
            ],
            "dependsOn": [],
            "metadata": {
                "listId": list_id,
                "description": info["description"],
            },
        }


MODELS_MANIFEST_URL = "https://storage.googleapis.com/moz-fx-translations-data--303e-prod-translations-data/db/models.json"
DICTIONARY_BASE_URL = "https://offline-translator.davidv.dev/dictionaries"
DICT_VERSION = 1

LANGUAGE_NAMES = {
    "af": "Afrikaans",
    "ar": "Arabic",
    "az": "Azerbaijani",
    "be": "Belarusian",
    "bg": "Bulgarian",
    "bn": "Bengali",
    "bs": "Bosnian",
    "ca": "Catalan",
    "cs": "Czech",
    "da": "Danish",
    "de": "German",
    "el": "Greek",
    "en": "English",
    "es": "Spanish",
    "et": "Estonian",
    "eu": "Basque",
    "fa": "Persian",
    "fi": "Finnish",
    "fr": "French",
    "gl": "Galician",
    "gu": "Gujarati",
    "he": "Hebrew",
    "hi": "Hindi",
    "hr": "Croatian",
    "hu": "Hungarian",
    "id": "Indonesian",
    "is": "Icelandic",
    "it": "Italian",
    "ja": "Japanese",
    "ka": "Georgian",
    "kn": "Kannada",
    "ko": "Korean",
    "lt": "Lithuanian",
    "lv": "Latvian",
    "ml": "Malayalam",
    "mr": "Marathi",
    "ms": "Malay",
    "nb": "Norwegian Bokmal",
    "nl": "Dutch",
    "nn": "Norwegian Nynorsk",
    "no": "Norwegian",
    "pl": "Polish",
    "pt": "Portuguese",
    "ro": "Romanian",
    "ru": "Russian",
    "sk": "Slovak",
    "sl": "Slovenian",
    "sq": "Albanian",
    "sr": "Serbian",
    "sv": "Swedish",
    "sw": "Swahili",
    "ta": "Tamil",
    "te": "Telugu",
    "th": "Thai",
    "tl": "Tagalog",
    "tr": "Turkish",
    "ug": "Uyghur",
    "uk": "Ukrainian",
    "ur": "Urdu",
    "vi": "Vietnamese",
    "zh": "Chinese (简体)",
    "zh_hant": "Chinese (繁體)",
}


SHORT_DISPLAY_NAMES = {
    "zh": "简体",
    "zh_hant": "繁體",
    "nb": "Bokmal",
    "nn": "Nynorsk",
}

LANGUAGE_SCRIPTS = {
    "af": "Latn",
    "ar": "Arab",
    "az": "Latn",
    "be": "Cyrl",
    "bg": "Cyrl",
    "bn": "Beng",
    "bs": "Latn",
    "ca": "Latn",
    "cs": "Latn",
    "da": "Latn",
    "de": "Latn",
    "el": "Grek",
    "en": "Latn",
    "es": "Latn",
    "et": "Latn",
    "eu": "Latn",
    "fa": "Arab",
    "fi": "Latn",
    "fr": "Latn",
    "gl": "Latn",
    "gu": "Gujr",
    "he": "Hebr",
    "hi": "Deva",
    "hr": "Latn",
    "hu": "Latn",
    "id": "Latn",
    "is": "Latn",
    "it": "Latn",
    "ja": "Jpan",
    "ka": "Geor",
    "kn": "Knda",
    "ko": "Hang",
    "lt": "Latn",
    "lv": "Latn",
    "ml": "Mlym",
    "mr": "Deva",
    "ms": "Latn",
    "nb": "Latn",
    "nl": "Latn",
    "nn": "Latn",
    "no": "Latn",
    "pl": "Latn",
    "pt": "Latn",
    "ro": "Latn",
    "ru": "Cyrl",
    "sk": "Latn",
    "sl": "Latn",
    "sq": "Latn",
    "sr": "Cyrl",
    "sv": "Latn",
    "sw": "Latn",
    "ta": "Taml",
    "te": "Telu",
    "th": "Thai",
    "tl": "Latn",
    "tr": "Latn",
    "ug": "Arab",
    "uk": "Cyrl",
    "ur": "Arab",
    "vi": "Latn",
    "zh": "Hans",
    "zh_hant": "Hant",
}

MODEL_TYPE_PRIORITY = {
    "tiny": 1,
    "base": 2,
    "base-memory": 3,
}

RELEASE_STATUS_PRIORITY = {
    "Release Android": 4,
    "Release": 3,
    "Release Desktop": 2,
    "Nightly": 1,
}

MANIFEST_FILE_TYPES = {
    "model": "model",
    "lexicalShortlist": "lex",
    "vocab": "vocab",
    "srcVocab": "srcVocab",
    "trgVocab": "tgtVocab",
}

DICTIONARY_CODE_OVERRIDES = {
    "zh_hant": "zh",
    "bs": "hr",
    "sr": "hr",
}

EXTRA_FILES = {
    "ja": ["mucab.bin"],
}

# The language list is derived from the translation manifest, so a language with
# a voice but no translation pair would never reach the catalog and `merge_tts`
# would drop its voices. These carry TTS (and dictionaries/OCR) with both
# translation directions absent.
TTS_ONLY_LANGUAGES = {"ka"}


def strip_compression_suffix(filename: str) -> str:
    if filename.endswith(".gz"):
        return filename[:-3]
    return filename


def is_experimental_release(release_status: str | None) -> bool:
    return not (release_status or "").startswith("Release")


def select_best_entry(entries: list[dict]) -> dict:
    def rank(entry: dict) -> tuple[int, int]:
        release = RELEASE_STATUS_PRIORITY.get(entry.get("releaseStatus"), 0)
        architecture = MODEL_TYPE_PRIORITY.get(entry.get("architecture", ""), 0)
        return (release, architecture)

    return max(entries, key=rank)


def _entry_files(entry: dict) -> dict:
    files = {}
    for manifest_file_type, file_type in MANIFEST_FILE_TYPES.items():
        file_info = entry["files"].get(manifest_file_type)
        if file_info is None:
            continue
        path = file_info["path"]
        files[file_type] = {
            "name": strip_compression_suffix(path.rsplit("/", 1)[-1]),
            "sizeBytes": 0,
            "path": path,
        }
    return files


def pair_variant_entries(entries: list[dict]) -> list[tuple[dict, int]]:
    """(entry, priority) per shipped variant, lowest priority first.

    A list carrying explicit `priority` is priority variants of ONE model size
    (our home-trained packs — v1, v2, ...): keep them all, so the app installs
    the highest and offers it as an upgrade over a lower one already on disk. A
    list WITHOUT priority is architecture/release variants from upstream
    (tiny/base/base-memory, Release/Nightly), where select_best_entry picks the
    single best. We only make one size, so filtering custom models by best is
    wrong — that would drop the upgrade path.
    """
    if any("priority" in entry for entry in entries):
        ranked = sorted(entries, key=lambda entry: entry.get("priority", 0))
        return [(entry, entry.get("priority", 0)) for entry in ranked]
    return [(select_best_entry(entries), 0)]


def build_pair_files(manifest: dict) -> dict[tuple[str, str], dict]:
    pair_files = {}

    for pair_key, entries in manifest["models"].items():
        variant_entries = pair_variant_entries(entries)
        primary = variant_entries[-1][0]  # highest priority = the upgrade target
        src = primary["sourceLanguage"]
        tgt = primary["targetLanguage"]

        missing_languages = [code for code in (src, tgt) if code not in LANGUAGE_NAMES]
        if missing_languages:
            missing = ", ".join(missing_languages)
            print(
                f"Skipping model pair {pair_key}: missing language metadata for {missing}",
                file=sys.stderr,
            )
            continue

        pair_files[(src, tgt)] = {
            "variants": [
                {"files": _entry_files(entry), "priority": priority}
                for entry, priority in variant_entries
            ],
            "experimental": is_experimental_release(primary.get("releaseStatus")),
        }

    return pair_files


def _variant_direction(files: dict, priority: int) -> dict | None:
    model = files.get("model")
    lex = files.get("lex")
    vocab = files.get("vocab")
    src_vocab = files.get("srcVocab", vocab)
    tgt_vocab = files.get("tgtVocab", vocab)
    if not all([model, lex, src_vocab, tgt_vocab]):
        return None
    return {
        "model": model,
        "srcVocab": src_vocab,
        "tgtVocab": tgt_vocab,
        "lex": lex,
        "priority": priority,
    }


def build_language_data(pair_files: dict[tuple[str, str], dict]) -> tuple[dict, dict, set[str]]:
    from_english = {}
    to_english = {}

    for (src, tgt), pair in pair_files.items():
        if src != "en" and tgt != "en":
            continue

        variants = []
        for variant in pair["variants"]:
            resolved = _variant_direction(variant["files"], variant["priority"])
            if resolved is not None:
                variants.append(resolved)

        if not variants:
            continue

        entry = {"variants": variants, "experimental": pair["experimental"]}

        if src == "en":
            from_english[tgt] = entry
        else:
            to_english[src] = entry

    all_languages = set(from_english.keys()) | set(to_english.keys()) | {"en"}
    return from_english, to_english, all_languages


def format_direction(entry: dict) -> dict:
    return {
        "variants": entry["variants"],
        "experimental": entry["experimental"],
    }


def build_language_index(
    *,
    models_manifest: dict,
    dictionary_base_url: str = DICTIONARY_BASE_URL,
    dictionary_version: int = DICT_VERSION,
) -> dict:
    pair_files = build_pair_files(models_manifest)
    from_english, to_english, all_languages = build_language_data(pair_files)

    languages = []
    for lang_code in sorted(all_languages | TTS_ONLY_LANGUAGES):
        if lang_code not in LANGUAGE_NAMES or lang_code not in LANGUAGE_SCRIPTS:
            continue

        languages.append(
            {
                "code": lang_code,
                "name": LANGUAGE_NAMES[lang_code],
                "shortName": SHORT_DISPLAY_NAMES.get(lang_code, LANGUAGE_NAMES[lang_code]),
                "script": LANGUAGE_SCRIPTS[lang_code],
                "dictionaryCode": DICTIONARY_CODE_OVERRIDES.get(lang_code, lang_code),
                "toEnglish": format_direction(to_english[lang_code]) if lang_code in to_english else None,
                "fromEnglish": format_direction(from_english[lang_code]) if lang_code in from_english else None,
                "extraFiles": EXTRA_FILES.get(lang_code, []),
            }
        )

    return {
        "version": 1,
        "updatedAt": int(time.time()),
        "translationModelsBaseUrl": models_manifest["baseUrl"].rstrip("/"),
        "dictionaryBaseUrl": dictionary_base_url.rstrip("/"),
        "dictionaryVersion": int(dictionary_version),
        "languages": languages,
    }


def build_source_catalog(
    *,
    models_manifest: dict,
    dictionary_index: dict,
    voices: dict,
    piper_base_url: str = catalog_tts.PIPER_BASE_URL,
    tts_base_url: str = catalog_tts.TTS_BASE_URL,
    tts_version: int = catalog_tts.TTS_VERSION,
    espeak_core_zip_size: int = 0,
) -> dict:
    language_index = build_language_index(
        models_manifest=models_manifest,
        dictionary_version=dictionary_index["version"],
    )
    base_catalog = catalog_base.convert_v1_to_v2(language_index, dictionary_index)
    catalog_tinytranslate.add_tinytranslate_packs(base_catalog, dictionary_index, DICTIONARY_BASE_URL)
    catalog = catalog_tts.merge_tts(
        base_catalog=base_catalog,
        voices=voices,
        piper_base_url=piper_base_url,
        tts_base_url=tts_base_url,
        tts_version=tts_version,
        espeak_core_zip_size=espeak_core_zip_size,
    )
    add_adblock_packs(catalog)
    catalog_doc_detect.add_doc_detect_pack(catalog)
    catalog_ppocr.add_ppocr_packs(catalog)
    catalog_asr.add_asr_packs(catalog)
    catalog_mirror.apply_mirror_paths(catalog)
    catalog.setdefault("sources", {})
    catalog["sources"].update(
        {
            "gcsModelsUrl": MODELS_MANIFEST_URL,
            "gcsModelsGenerated": models_manifest.get("generated"),
            "dictionaryIndexVersion": int(dictionary_index["version"]),
            "piperVoiceCount": len(voices),
        }
    )
    return catalog
