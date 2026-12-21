# Collieglot

<p align="center">
  <img src="fastlane/metadata/android/en-US/images/icon.png" alt="Collieglot icon" width="240">
</p>

Collieglot is a fork of [Offline Translator](https://github.com/DavidVentura/offline-translator) for on-device text translation on Android. Open **Set up model** to search and download any of Offline Translator’s 121 direct translation directions. The APK contains no model files. Once a model is installed, you can use it offline in Collieglot and in compatible versions of Collie TrailBlazer after granting access.

For a pair such as Spanish to German, download Spanish to English and English to German. Collieglot and compatible TrailBlazer versions can then translate through English on your device.

See [model setup](docs/models/POLICY.md) for manual imports and [Collieglot releases](https://github.com/0cwa/Collieglot/releases) for release-specific capabilities.

## Get Collieglot

<p align="center">
  <a href="https://apps.obtainium.imranr.dev/redirect?r=obtainium://app/%7B%22id%22%3A%22org.collieglot.translator%22%2C%22url%22%3A%22https%3A%2F%2Fgithub.com%2F0cwa%2FCollieglot%22%2C%22author%22%3A%220cwa%22%2C%22name%22%3A%22Collieglot%22%2C%22additionalSettings%22%3A%22%7B%5C%22includePrereleases%5C%22%3Afalse%2C%5C%22apkFilterRegEx%5C%22%3A%5C%22%5ECollieglot-v.%2A-arm64-v8a%5C%5C%5C%5C.apk%24%5C%22%7D%22%7D"><img src="docs/assets/badge_obtainium.png" alt="Get Collieglot with Obtainium" height="80"></a>
  <a href="https://repo.collie.im/" title="Collieglot on the Collie F-Droid repository"><img src="docs/assets/badge_fdroid.svg" alt="Get Collieglot from the Collie F-Droid repository" height="80"></a>
</p>

Join the [Collieglot Matrix room](https://link.sable.moe/#/!WOjUHnJZbG2i9rCnA6yI41VyBa8P3Gq6DA56Jo-pgHg?via=worldethicaldataforum.org&via=matrix.org&via=worldethicaldata.org).

The Collieglot APK uses package `org.collieglot.translator` and signing certificate SHA-256 `1bbe9d70013539dfa950f6042169b28c832cad61cd0dc547573cbdfe92c4ce25`.

You can also download an APK from [GitHub Releases](https://github.com/0cwa/Collieglot/releases). Install it on Android, open **Set up model**, and download a direction before translating. Compatible [Collie IM](https://github.com/0cwa/collieim-android) TrailBlazer versions can request translations after you grant access; see the [translation provider contract](docs/contracts/translation-provider-ipc-v1.md) and [release notes](docs/release/v0.3.0.md).

For offline imports, follow [model setup](docs/models/POLICY.md): Collieglot imports the compressed files through the app and stores verified models privately. [OFFLINE_SETUP.md](OFFLINE_SETUP.md) describes the upstream setup after linking to the Collieglot guide.

## Build and test

Clone with recursive submodules. The build workflow uses a Docker image and builds the ordinary upstream variants for both `arm64-v8a` and `armeabi-v7a`:

```sh
docker build --pull -t collieglot-build .
docker run --rm -v "$PWD:/build/build/dev.davidv.translator/" --user "$(id -u):$(id -g)" collieglot-build ./gradlew --no-daemon assembleRelease -PtargetAbi=arm64-v8a
python3 tooling/ci/check.py
python3 -m unittest discover -s tooling/ci -v
```

Replace `arm64-v8a` with `armeabi-v7a` for the other CI build. The release workflow builds the Collieglot production candidate with `assembleHardenedRelease assembleHardenedReleaseLike assembleHardenedReleaseLikeAndroidTest -PhardenedProfile=true -PcollieglotProduction=true -PtargetAbi=arm64-v8a` using the same Gradle wrapper and container. Device tests and production signing require additional setup; see the [release procedure](docs/release/README.md). An unsigned local build is not a signed release.

## Community, translations, and contributing

Join the [Collie IM Matrix room](https://matrix.to/#/#collieim:worldethicaldataforum.org) or [Discussions](https://github.com/0cwa/collieim-android/discussions). Report issues or contribute pull requests via [Collieglot issues](https://github.com/0cwa/Collieglot/issues); report security concerns through [security advisories](https://github.com/0cwa/Collieglot/security/advisories/new).

Collieglot does not yet have its own Hosted Weblate project. Its strings are in `app/src/main/res/values*`; contributions are welcome through pull requests. The upstream project has its own Weblate below. To translate Collie IM Android, visit [Collie IM on Hosted Weblate](https://hosted.weblate.org/engage/collie-im/).

[![Translation status](https://hosted.weblate.org/widget/collie-im/svg-badge.svg)](https://hosted.weblate.org/engage/collie-im/?utm_source=widget)

Support Collie on [Liberapay](https://liberapay.com/Collie/) or [GitHub Sponsors](https://github.com/sponsors/0cwa).

## Collie projects

- [collieim-android](https://github.com/0cwa/collieim-android) ([collie.im](https://collie.im), [F-Droid](https://repo.collie.im/))
- [Collie-Desktop](https://github.com/0cwa/Collie-Desktop)
- [collie-pack](https://github.com/0cwa/collie-pack)
- [colliesocket](https://github.com/0cwa/colliesocket)
- [collie-whistle](https://github.com/0cwa/collie-whistle)
- [collie-barkup](https://github.com/0cwa/collie-barkup)
- [collie-howl](https://github.com/0cwa/collie-howl)
- [collie-release-engineering](https://github.com/0cwa/collie-release-engineering)

## License

See [LICENSE](LICENSE).

The section below preserves upstream Offline Translator context. Its package ID, signing certificate, Weblate project, and funding links refer to upstream, not Collieglot.

## Upstream Offline Translator

[![Translation status](https://hosted.weblate.org/widget/offline-translator/offline-translator/language-badge.svg?threshold=0)](https://hosted.weblate.org/engage/offline-translator/)

An Android translator app that performs text, PDF/ODT documents and image translation completely offline using on-device models.

Supports automatic language detection and transliteration for non-latin scripts. There's also a built-in word dictionary.

This project is hosted on [GitHub](https://github.com/DavidVentura/offline-translator) and mirrored to [Codeberg](https://codeberg.org/davidv/offline-translator).


### How It Works

**Complete offline translation** - download language packs once, translate forever without internet.

Language packs contain the full translation models, translation happens _on your device_, no requests are sent to external servers.

### Upstream Offline Translator screenshots

[<img src="https://raw.githubusercontent.com/DavidVentura/offline-translator/master/fastlane/metadata/android/en-US/images/phoneScreenshots/03_transliteration.png" width="200px">](https://raw.githubusercontent.com/DavidVentura/offline-translator/master/fastlane/metadata/android/en-US/images/phoneScreenshots/03_transliteration.png)
[<img src="https://raw.githubusercontent.com/DavidVentura/offline-translator/master/fastlane/metadata/android/en-US/images/phoneScreenshots/02_image_translation.png" width="200px">](https://raw.githubusercontent.com/DavidVentura/offline-translator/master/fastlane/metadata/android/en-US/images/phoneScreenshots/02_image_translation.png)
[<img src="https://raw.githubusercontent.com/DavidVentura/offline-translator/master/fastlane/metadata/android/en-US/images/phoneScreenshots/05_language_packs.png" width="200px">](https://raw.githubusercontent.com/DavidVentura/offline-translator/master/fastlane/metadata/android/en-US/images/phoneScreenshots/05_language_packs.png)
[<img src="https://raw.githubusercontent.com/DavidVentura/offline-translator/master/fastlane/metadata/android/en-US/images/phoneScreenshots/07_dictionary.png" width="200px">](https://raw.githubusercontent.com/DavidVentura/offline-translator/master/fastlane/metadata/android/en-US/images/phoneScreenshots/07_dictionary.png)

https://github.com/user-attachments/assets/bf774a4f-3d58-49b7-b4e2-cb30eb395b39

### Upstream Offline Translator languages

- Afrikaans
- Albanian
- Arabic
- Azerbaijani
- Basque
- Belarusian
- Bengali
- Bosnian
- Bulgarian
- Catalan
- Chinese (简体)
- Chinese (繁體)
- Croatian
- Czech
- Danish
- Dutch
- English
- Estonian
- Finnish
- French
- Galician
- Georgian
- German
- Greek
- Gujarati
- Hebrew
- Hindi
- Hungarian
- Icelandic
- Indonesian
- Italian
- Japanese
- Kannada
- Korean
- Latvian
- Lithuanian
- Malay
- Malayalam
- Marathi
- Norwegian
- Norwegian Bokmål
- Norwegian Nynorsk
- Persian
- Polish
- Portuguese
- Romanian
- Russian
- Serbian
- Slovak
- Slovenian
- Spanish
- Swahili
- Swedish
- Tagalog
- Tamil
- Telugu
- Thai
- Turkish
- Ukrainian
- Urdu
- Uyghur
- Vietnamese

### Tech

- Translation models are Firefox' [translations models](https://github.com/mozilla/translations)
- OCR models are [PaddleOCR](https://github.com/PaddlePaddle/PaddleOCR)
- Automatic language detection is done via [cld2](https://github.com/CLD2Owners/cld2)
- Dictionary is based on data from Wiktionary, exported by [Kaikki](https://kaikki.org/)
  - For Japanese specifically, there's a second "word dictionary" (Mecab) for transliterating Kanji
- TTS uses [Piper](https://github.com/OHF-Voice/piper1-gpl), [Coqui](https://github.com/coqui-ai/tts), [Kokoro](https://github.com/hexgrad/kokoro), [MMS](https://huggingface.co/facebook/mms-tts), [Sherpa ONNX](https://github.com/k2-fsa/sherpa-onnx), [Mimic3](https://github.com/MycroftAI/mimic3) voices
- PDF surgery uses [mupdf](https://github.com/ArtifexSoftware/mupdf) and [lopdf](https://github.com/J-F-Liu/lopdf)
- Inference engines are:
  - Translation models: [slimt](https://github.com/jerinphilip/slimt)
  - Paddle OCR, TTS, document alignment: [MNN](https://github.com/alibaba/MNN/)

### Features & How to Use

| Feature | How to trigger |
|---|---|
| Translate text | Share text from any app, or type directly |
| Translate text (mini popup) | Long-press text on any app → tap "Translate" in the copy/share bar |
| Translate a URL | Share a link from any app |
| Translate an image | Share an image from any app |
| Translate a document | Open the documents tab inside the app |
| Dictionary lookup | Long-press a word inside the app |
| Change TTS voice / speed | Long-press the play button |

#### For developers

This app exposes an API (see `ITranslationService.aidl`) that other apps can use to request translations.


### Manual offline setup

If you want to use this app on a device with no internet access, you can put the language files on `Documents/dev.davidv.translator`. Check
`OFFLINE_SETUP.md` for details.

### Upstream signing certificate

SHA-256 hash of signing certificate: `2B:38:06:E7:45:D8:09:01:8A:51:BE:58:D0:63:5F:FC:74:CC:97:33:43:94:07:AB:1E:D0:42:4A:4D:B3:E1:FB`

### Funding

<img src="https://nlnet.nl/logo/banner.svg" width="200px">

This project was funded through the [NGI Mobifree Fund](https://nlnet.nl/mobifree), a fund established by [NLnet](https://nlnet.nl).

---

If you want, you can help pay for the CDN costs:

<a href="https://liberapay.com/DavidV/donate"><img alt="Donate using Liberapay" src="https://liberapay.com/assets/widgets/donate.svg"></a>

### Building

```sh
bash build.sh
```

will trigger a build in a docker container, matching the CI environment.

### Releasing

- Bump `app/build.gradle.kts` versionName and versionCode
- Create a changelog in `fastlane/metadata/android/en-US/changelogs` as `${versionCode*10+1}.txt` (and `+2`)
- Build: `bash build.sh`
- Sign: `bash sign-apk.sh keystore.jks keystorepass pass alias`
- Create a tag that is `v${versionName}` (eg: `v0.1.0`)
- Create a Github release named `v${versionName}` (eg: `v0.1.0`)
  - Upload both signed APKs to the release
  - `gh release create --prerelease v0.4.0-rc1 -F fastlane/metadata/android/en-US/changelogs/XX1.txt signed/translator-arm64-0.4.0.apk signed/translator-armv7-0.4.0.apk`

Each ABI gets a unique versionCode: `versionCode * 10 + abiOffset` (armv7=1, arm64=2, x86=3, x86\_64=4).

### Signing APK
```sh
bash sign-apk.sh keystore.jks keystorepass pass alias
```

will sign the APKs built by `build.sh` and place the signed copies in `signed/translator-{arm64,armv7}-${version}.apk`
