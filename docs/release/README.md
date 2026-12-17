# Collieglot release automation

The release targets the hardened Android app on `arm64-v8a`. The production
build properties are `-PhardenedProfile=true -PcollieglotProduction=true`. The APK
uses application ID `org.collieglot.translator`, the launcher label Collieglot,
version name `0.3.0`, and ABI-specific version code `42`. Development builds
use Collieglot Dev and `org.collieglot.translator.dev`.

1. Run **Collieglot release** on `master` with the full commit SHA in
   `source_sha` and **publish** off. Use that exact unsigned artifact. The same
   job exercises a debug-signed, release-like build with the production package
   using Android 15’s ARM64 translation on a hosted emulator in light and dark
   mode. Record the emulator coverage and any evidence from physical devices.
2. Apply the [release support policy](support-policy.md). Review every shipped
   dependency, make corresponding source and required notices available, and
   record the integrated upstream rehearsal, independent build comparison and
   tested Android/ABI/model matrix. Include model provenance, device coverage,
   support review conditions, and source links in `docs/release/v0.3.0.md`, and
   add a plain-text F-Droid changelog (≤ 500 characters) at
   `fastlane/metadata/android/en-US/changelogs/<versionCode>.txt`. The
   APK contains the approved model policy. Users download or import model files separately.
   See the [native inventory](../dependencies/native-inventory.md) for open
   distribution questions.
3. Sign the verified artifact locally with the production Android key. Run
   `zipalign -P 16 -f 4` before `apksigner sign`. Name the result
   `Collieglot-v0.3.0-arm64-v8a.apk` and run
   `sha256sum Collieglot-v0.3.0-arm64-v8a.apk > Collieglot-v0.3.0-arm64-v8a.apk.sha256`.
   Keep a recoverable copy of the key and store only its lowercase,
   separator-free certificate fingerprint in the repository Actions variable
   `COLLIEGLOT_CERT_SHA256`.
4. Create a GitHub draft release for `collieglot-v0.3.0` targeting the reviewed SHA. Title
   the release **Collieglot 0.3.0**, use the tracked notes as its body, and
   attach the APK and checksum. Keep both exact files through publication.
   If staging stops partway, resume the same draft with those files.
5. Dispatch the workflow on the same commit with **publish** on and the signed
   APK's `apk_sha256`. The workflow checks the draft, APK, checksum and signer.
   It creates the lightweight tag if absent, checks that it points to the
   reviewed commit, and publishes the draft. Keep GitHub Immutable Releases
   enabled and restrict changes to the release tag with a repository tag
   ruleset. Leave the draft untouched while the workflow publishes it.
   Publication retries verify the same assets and never overwrite them.

The build checks ZIP alignment. Android support claims for 16 KiB page size
also require ELF segment checks and tested device evidence.
