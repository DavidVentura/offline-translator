"""Languages translated by the tinytranslate engine.

Every direction runs the shared core plus the source's encoder and the target's
decoder, so the files sit in per-language packs that the directions depend on.
"""

import catalog_base


ENGINE = "tinytranslate"
COMPONENT_FEATURE = "tinytranslateComponent"
CORE_PACK_ID = "tinytranslate-core"
MODELS_REVISION = "7a5531ca12c0712394664dd7dc9f94d888c9a6c5"
MODELS_URL = f"https://github.com/dkaraush/tinytranslate/raw/{MODELS_REVISION}/models"
PIVOT = "en"

# code -> (name, ISO 15924 script)
LANGUAGES = {
    "am": ("Amharic", "Ethi"),
    "as": ("Assamese", "Beng"),
    "ba": ("Bashkir", "Cyrl"),
    "cy": ("Welsh", "Latn"),
    "hy": ("Armenian", "Armn"),
    "jv": ("Javanese", "Latn"),
    "kk": ("Kazakh", "Cyrl"),
    "km": ("Khmer", "Khmr"),
    "ku": ("Kurdish", "Latn"),
    "ky": ("Kyrgyz", "Cyrl"),
    "lo": ("Lao", "Laoo"),
    "mk": ("Macedonian", "Cyrl"),
    "mn": ("Mongolian", "Cyrl"),
    "mt": ("Maltese", "Latn"),
    "my": ("Burmese", "Mymr"),
    "ne": ("Nepali", "Deva"),
    "or": ("Odia", "Orya"),
    "pa": ("Punjabi", "Guru"),
    "ps": ("Pashto", "Arab"),
    "si": ("Sinhala", "Sinh"),
    "so": ("Somali", "Latn"),
    "tg": ("Tajik", "Cyrl"),
    "tk": ("Turkmen", "Latn"),
    "tt": ("Tatar", "Cyrl"),
    "uz": ("Uzbek", "Latn"),
    "yue": ("Cantonese", "Hant"),
}


def language_pack_id(code: str) -> str:
    return f"{ENGINE}-{code}"


def _file(stem: str, role: str) -> dict:
    name = f"{stem}.ttpack"
    return catalog_base.make_file(
        name=name,
        size_bytes=0,
        install_path=f"bin/{ENGINE}/{name}",
        url=f"{MODELS_URL}/{name}.gz",
        role=role,
        source_path=f"{name}.gz",
    )


def add_tinytranslate_packs(catalog: dict, dictionary_index: dict, dictionary_base_url: str) -> None:
    languages = catalog["languages"]
    packs = catalog["packs"]

    packs[CORE_PACK_ID] = {
        "feature": COMPONENT_FEATURE,
        "files": [_file("core", "sharedCore")],
        "dependsOn": [],
    }
    for code in (PIVOT, *LANGUAGES):
        packs[language_pack_id(code)] = {
            "feature": COMPONENT_FEATURE,
            "language": code,
            "files": [
                _file(code, "languageEmbedding"),
                _file(f"{code}_in", "encoder"),
                _file(f"{code}_out", "decoder"),
            ],
            "dependsOn": [],
        }

    for code, (name, script) in LANGUAGES.items():
        if code in languages:
            raise ValueError(f"{code}: already translated by another engine")
        languages[code] = {
            "meta": {"code": code, "name": name, "shortName": name, "script": script},
            "assets": {},
        }
        for source, target in ((code, PIVOT), (PIVOT, code)):
            pack_id = catalog_base.make_translation_pack_id(source, target)
            packs[pack_id] = {
                "feature": "translation",
                "engine": ENGINE,
                "from": source,
                "to": target,
                "experimental": True,
                "files": [],
                "dependsOn": [CORE_PACK_ID, language_pack_id(source), language_pack_id(target)],
            }
            for language in (source, target):
                catalog_base.add_language_asset_ref(languages[language], "translate", pack_id)

    catalog_base.add_dictionary_packs(
        languages,
        packs,
        dictionary_index,
        {code: [code] for code in LANGUAGES},
        dictionary_base_url,
        dictionary_index["version"],
    )
    catalog_base.normalize_language_assets(languages)
    catalog["languages"] = {code: languages[code] for code in sorted(languages)}
