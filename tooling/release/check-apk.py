"""Check the package and manifest of the Collieglot production APK."""

import json
import os
from pathlib import Path, PurePosixPath
import subprocess
import sys
import unicodedata
from xml.etree import ElementTree
from zipfile import ZipFile

ANDROID = "{http://schemas.android.com/apk/res/android}"
ROOT = Path(__file__).resolve().parents[2]
PACKAGE = "org.collieglot.translator"
TRAILBLAZER_PACKAGE = "im.collie.app.trailblazer"
PROVIDER_ACTIONS = [
    "org.collie.translation.ipc.v1.action.TRANSLATE",
    "org.collie.translation.ipc.v2.action.TRANSLATE",
]
REQUIRED_PERMISSIONS = {
    "android.permission.INTERNET",
    "android.permission.CAMERA",
    "android.permission.FOREGROUND_SERVICE",
    "android.permission.POST_NOTIFICATIONS",
}
ALLOWED_PERMISSIONS = REQUIRED_PERMISSIONS | {
    "android.permission.WRITE_EXTERNAL_STORAGE",
    "android.permission.READ_EXTERNAL_STORAGE",
    "android.permission.MANAGE_EXTERNAL_STORAGE",
    "android.permission.FOREGROUND_SERVICE_SPECIAL_USE",
    "android.permission.FOREGROUND_SERVICE_DATA_SYNC",
    "android.permission.FOREGROUND_SERVICE_MEDIA_PROJECTION",
    "android.permission.SYSTEM_ALERT_WINDOW",
    "android.permission.RECEIVE_BOOT_COMPLETED",
    "android.permission.FLASHLIGHT",
    "android.permission.WAKE_LOCK",
    PACKAGE + ".DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION",
}
REQUIRED_ACTIVITIES = {
    "dev.davidv.translator.MainActivity": "true",
    "dev.davidv.translator.ProcessTextActivity": "true",
    "dev.davidv.translator.browser.BrowserActivity": "false",
    "dev.davidv.translator.ipc.ProviderAccessActivity": "false",
    "dev.davidv.translator.ipc.ProviderOnboardingActivity": "true",
    "dev.davidv.translator.privacy.HardenedActivity": "false",
    "dev.davidv.translator.privacy.ImportActivity": "false",
    "dev.davidv.translator.ui.ModelSetupActivity": "false",
    "dev.davidv.translator.TranslatorTtsDataActivity": "true",
    "dev.davidv.translator.TranslatorTtsSettingsRelayActivity": "true",
    "dev.davidv.translator.screenTranslate.ScreenCaptureRequestActivity": "false",
}
REQUIRED_SERVICES = {
    "dev.davidv.translator.ipc.TranslationProviderService": "true",
    "dev.davidv.translator.screenTranslate.ScreenTranslateService": "false",
    "dev.davidv.translator.DownloadService": "false",
    "dev.davidv.translator.DocumentTranslationService": "false",
    "dev.davidv.translator.TranslationApiService": "false",
    "dev.davidv.translator.QuickTranslateTileService": "true",
    "dev.davidv.translator.screenTranslate.LiveScreenTileService": "true",
    "dev.davidv.translator.TranslatorTtsService": "true",
    "dev.davidv.translator.accessibilityOverlay.TranslatorAccessibilityService": "true",
    "dev.davidv.translator.assistantOverlay.TranslatorVoiceInteractionService": "true",
    "dev.davidv.translator.assistantOverlay.TranslatorVoiceInteractionSessionService": "true",
    "dev.davidv.translator.assistantOverlay.TranslatorRecognitionService": "true",
}
PRODUCTION_ASSETS = {
    "assets/Readability.js",
    "assets/adblock-cosmetic.js",
    "assets/index_v7.json",
    "assets/reader-mode.js",
    "assets/translator.js",
    "assets/model-policy.json",
    "assets/third-party-notices.txt.gzip",
    "assets/dexopt/baseline.prof",
    "assets/dexopt/baseline.profm",
}


def need(condition, message):
    if not condition:
        raise SystemExit(message)


def check(apk):
    sdk = Path(os.environ["ANDROID_HOME"])
    analyzer = sdk / "cmdline-tools/latest/bin/apkanalyzer"
    aapt = sdk / "build-tools/35.0.0/aapt2"
    manifest = ElementTree.fromstring(
        subprocess.check_output([analyzer, "manifest", "print", apk])
    )
    badging = subprocess.check_output([aapt, "dump", "badging", apk], text=True).splitlines()
    need(manifest.get("package") == PACKAGE, "Unexpected package")
    need(manifest.get(ANDROID + "versionName") == "0.3.0", "Unexpected version name")
    version_code = manifest.get(ANDROID + "versionCode")
    need(version_code == "42", "Unexpected version code")
    changelog = ROOT / f"fastlane/metadata/android/en-US/changelogs/{version_code}.txt"
    need(changelog.is_file(), f"Missing F-Droid changelog: {changelog.relative_to(ROOT)}")
    changelog_text = changelog.read_text(encoding="utf-8").strip()
    need(
        0 < len(changelog_text) <= 500
        and not any(unicodedata.category(c) == "Cc" and c not in "\n\r\t" for c in changelog_text),
        f"Invalid F-Droid changelog: {changelog.relative_to(ROOT)}",
    )
    need("application-label:'Collieglot'" in badging, "Unexpected application label")
    sdk_levels = manifest.find("uses-sdk")
    need(
        sdk_levels is not None
        and sdk_levels.get(ANDROID + "minSdkVersion") == "23"
        and sdk_levels.get(ANDROID + "targetSdkVersion") == "36",
        "Unexpected SDK levels",
    )
    permissions = {
        node.get(ANDROID + "name") for node in manifest if node.tag.startswith("uses-permission")
    }
    need(REQUIRED_PERMISSIONS <= permissions, f"Missing required permissions: {REQUIRED_PERMISSIONS - permissions}")
    need(permissions <= ALLOWED_PERMISSIONS, f"Unexpected permissions: {permissions - ALLOWED_PERMISSIONS}")

    queries = manifest.find("queries")
    need(queries is not None, "Queries element missing")
    queried_packages = {
        node.get(ANDROID + "name") for node in queries.findall("package")
    }
    queried_actions = {
        action.get(ANDROID + "name")
        for intent in queries.findall("intent")
        for action in intent.findall("action")
    }
    need(TRAILBLAZER_PACKAGE in queried_packages, "TrailBlazer package query missing")
    need(
        {"android.media.action.IMAGE_CAPTURE", "android.speech.action.RECOGNIZE_SPEECH"} <= queried_actions,
        "Missing upstream intent queries",
    )

    app = manifest.find("application")
    need(app is not None, "Application element missing")
    need(app.get(ANDROID + "name") == "dev.davidv.translator.HardenedTranslatorApplication",
         "Unexpected application class")
    need(app.get(ANDROID + "allowBackup") == "false", "Backup is enabled")
    need(app.get(ANDROID + "usesCleartextTraffic") == "false", "Cleartext traffic is enabled")

    services = {
        node.get(ANDROID + "name"): node
        for node in app.findall("service")
    }
    need("dev.davidv.translator.AidlTranslationService" not in services,
         "Legacy unauthenticated AIDL service must remain removed")
    for name, exported in REQUIRED_SERVICES.items():
        node = services.get(name)
        need(node is not None and node.get(ANDROID + "exported") == exported,
             f"Unexpected state for service {name}")
    provider_service = services["dev.davidv.translator.ipc.TranslationProviderService"]
    need(
        [node.get(ANDROID + "name") for node in provider_service.findall("intent-filter/action")] == PROVIDER_ACTIONS,
        "Unexpected translation service action",
    )

    activities = {
        node.get(ANDROID + "name"): node.get(ANDROID + "exported")
        for node in app.findall("activity")
    }
    for name, exported in REQUIRED_ACTIVITIES.items():
        need(activities.get(name) == exported, f"Unexpected state for activity {name}: {activities.get(name)}")
    need("dev.davidv.translator.ui.components.AppCropActivity" in activities, "AppCropActivity missing")
    need("dev.davidv.translator.ui.components.DocAlignActivity" in activities, "DocAlignActivity missing")

    aliases = {
        node.get(ANDROID + "name"): node
        for node in app.findall("activity-alias")
    }
    browser_alias = aliases.get("dev.davidv.translator.MainActivityBrowser")
    need(browser_alias is not None and browser_alias.get(ANDROID + "enabled") == "false",
         "MainActivityBrowser alias must stay disabled by default")

    with ZipFile(apk) as archive:
        asset_paths = {name for name in archive.namelist() if name.startswith("assets/") and not name.endswith("/")}
        need(asset_paths <= PRODUCTION_ASSETS, "Unexpected packaged assets; translation models must be downloaded")
        libraries = [PurePosixPath(path) for path in archive.namelist() if path.startswith("lib/") and path.endswith(".so")]
        need({path.parts[1] for path in libraries} == {"arm64-v8a"}, "Unexpected native ABI")
        need("libbindings.so" in {path.name for path in libraries}, "Translation library missing")
        need("libmodel_converter.so" not in {path.name for path in libraries}, "Legacy converter present")
        need("assets/model-policy.json" in asset_paths, "Approved model policy missing")
        policy = archive.read("assets/model-policy.json")
        need(policy == (ROOT / "app/src/hardened/assets/model-policy.json").read_bytes(),
             "Packaged policy differs from the reviewed policy")
        discovery = json.loads((ROOT / "tooling/models/translation-index.json").read_bytes())
        expected_routes = {
            tuple("zh-Hant" if entry[key] == "zh_hant" else entry[key] for key in ("from", "to"))
            for entry in discovery["packs"].values()
        }
        packs = json.loads(policy)["packs"]
        need(len(packs) == len(expected_routes) and {(pack["source"], pack["target"]) for pack in packs} == expected_routes,
             "Packaged policy must cover every direction from the pinned catalog")
        need("assets/third-party-notices.txt.gzip" in archive.namelist(), "Third-party notices missing")


if __name__ == "__main__":
    check(Path(sys.argv[1]))
