---
name: verify-collieglot
description: Run local verification checks for 0cwa/Collieglot (maintenance registry checks, unit tests, and ABI release APK build).
---

# Verify `Collieglot`

## Prerequisites
- Python 3.12+ for `tooling/ci/check.py` and `tooling/ci/test_maintenance.py`.
- Docker (or Android SDK + JDK 21) for ABI release APK builds matching `.github/workflows/build.yml`.

## Fast inner loop (matches `foundations.yml`)
```sh
python3 tooling/ci/check.py
PYTHONDONTWRITEBYTECODE=1 python3 -m unittest discover -s tooling/ci -v
```

## Full ABI APK build (matches `build.yml`)
```sh
docker build --pull -t collieglot-build .
./gradlew --no-daemon assembleRelease -PtargetAbi=arm64-v8a
```

## Cross-repo contract verification
When changing translation AIDL interfaces or signing/package identity, also run `python3 tooling/ci/check_translation_aidl.py` and `CollieglotIdentityTest` in `0cwa/collieim-android`.

## Repro-first and incident-to-check discipline
- Add a failing test in `tooling/ci/` or `app/src/test/` before fixing a bug.
- Any test run that collects 0 tests is a failure.
- Update this skill in the same PR when build, registry, or test commands change.
