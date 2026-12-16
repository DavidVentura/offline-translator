# Collieglot agent notes

- Downstream fork of `DavidVentura/offline-translator`; keep Collie changes small, isolated, and mergeable.
- Default branch is `master`. Sign commits and land changes through PRs with green `Maintenance checks` and `build (arm64-v8a, arm64)`.
- Run `.agents/skills/verify-collieglot/SKILL.md` before pushing; a test run that collected 0 tests failed.
- Any AIDL or package/signer contract change must stay aligned with `0cwa/collieim-android` (`tooling/ci/check_translation_aidl.py` and `CollieglotIdentityTest`).
- This repo is public. Name only projects with a public repo, or Collie Pack, and describe anything else generically ("the push provider", "the distributor").
