import json
import importlib.util
import shutil
import os
from pathlib import Path
import subprocess
import tempfile
import unittest

ROOT = Path(__file__).resolve().parents[2]
MERGE = ROOT / 'tooling/upstream/merge.py'
PARENT = ROOT / 'tooling/upstream/check_parent.py'
REPORT = ROOT / 'tooling/upstream/report.py'

class Maintenance(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory(dir=os.environ.get('TEST_SCRATCH'))
        self.repo = Path(self.tmp.name)
        self.git('init', '-q')
        self.git('config', 'user.email', 'fixture@example.invalid')
        self.git('config', 'user.name', 'Fixture')
        self.git('config', 'commit.gpgsign', 'false')
        (self.repo / 'old').write_text('original\n')
        self.git('add', '.')
        self.git('commit', '-qm', 'base')
        self.base = self.git('rev-parse', 'HEAD')
        self.git('branch', 'candidate')
    def tearDown(self): self.tmp.cleanup()
    def git(self, *args):
        return subprocess.check_output(['git', '-C', str(self.repo), *args], text=True).strip()
    def run_script(self, script, *args):
        return subprocess.run(['python3', str(script), *args], cwd=self.repo, text=True, capture_output=True)
    def commit(self, message):
        self.git('add', '-A'); self.git('commit', '-qm', message)
        return self.git('rev-parse', 'HEAD')
    def test_moved_ref_fails_before_mutation(self):
        self.git('checkout', '-q', 'candidate')
        (self.repo / 'new').write_text('new')
        self.commit('candidate')
        self.git('checkout', '-q', '-')
        r = self.run_script(MERGE, 'candidate', self.base, self.base, self.base)
        self.assertNotEqual(r.returncode, 0)
        self.assertEqual(self.git('rev-parse', 'HEAD'), self.base)
        self.assertFalse((self.repo / '.git/MERGE_HEAD').exists())
        self.assertEqual(self.git('status', '--porcelain'), '')
        r = self.run_script(MERGE, 'candidate', self.git('rev-parse', 'candidate'), self.base, self.git('rev-parse', 'candidate'))
        self.assertNotEqual(r.returncode, 0)
        self.assertFalse((self.repo / '.git/MERGE_HEAD').exists())
    def test_real_merge_and_wrong_parent(self):
        self.git('checkout', '-q', 'candidate')
        (self.repo / 'new').write_text('new')
        candidate = self.commit('candidate')
        self.git('checkout', '-q', '-')
        (self.repo / 'downstream').write_text('downstream')
        downstream = self.commit('downstream')
        self.assertEqual(self.run_script(MERGE, 'candidate', candidate, downstream, self.base).returncode, 0)
        self.git('commit', '-qm', 'merge')
        self.assertEqual(self.run_script(PARENT, 'HEAD', downstream, candidate).returncode, 0)
        self.assertNotEqual(self.run_script(PARENT, 'HEAD', candidate, downstream).returncode, 0)
    def test_modify_delete_conflict_and_readd_rename_report(self):
        self.git('checkout', '-q', 'candidate')
        (self.repo / 'old').write_text('modified\n')
        candidate = self.commit('modified')
        self.git('checkout', '-q', '-')
        self.git('rm', '-q', 'old'); downstream = self.commit('remove')
        self.assertNotEqual(self.run_script(MERGE, 'candidate', candidate, downstream, self.base).returncode, 0)
        self.assertIn('old', self.git('diff', '--name-only', '--diff-filter=U'))
        self.git('merge', '--abort')
        registry = self.repo / 'removals.json'
        registry.write_text(json.dumps({'removals': [{'path': 'old'}]}))
        seams = self.repo / 'seams.json'
        seams.write_text(json.dumps({'seams': [{'id': 'E-fixture', 'upstream_paths': ['old']}]}))
        r = self.run_script(REPORT, downstream, candidate, '--registry', str(registry), '--seams', str(seams))
        self.assertIn('removal: old', r.stdout)
        unchanged = self.run_script(REPORT, self.base, candidate, '--registry', str(registry), '--seams', str(seams))
        self.assertIn('removal present in candidate: old', unchanged.stdout)
        self.git('checkout', '-q', 'candidate')
        self.git('mv', 'old', 'renamed'); renamed = self.commit('rename')
        r = self.run_script(REPORT, candidate, renamed, '--registry', str(registry), '--seams', str(seams))
        self.assertIn('old -> renamed', r.stdout)
        self.assertIn('removal: old', r.stdout)
        self.assertIn('seam: E-fixture', r.stdout)
        self.git('rm', '-q', 'renamed'); removed = self.commit('upstream removal')
        (self.repo / 'old').write_text('reintroduced')
        readded = self.commit('upstream re-add')
        r = self.run_script(REPORT, removed, readded, '--registry', str(registry), '--seams', str(seams))
        self.assertIn('A old', r.stdout)
        self.assertIn('removal present in candidate: old', r.stdout)

    def test_registry_rejects_malformed_schema_and_overlapping_ownership(self):
        for name in ('tooling/upstream/sources.json', 'tooling/upstream/discovery.json', 'tooling/upstream/seams.json', 'tooling/upstream/persistent-removals.json', 'tooling/layers.toml'):
            target = self.repo / name
            target.parent.mkdir(parents=True, exist_ok=True)
            shutil.copy(ROOT / name, target)
        spec = importlib.util.spec_from_file_location('check', ROOT / 'tooling/ci/check.py')
        module = importlib.util.module_from_spec(spec); spec.loader.exec_module(module)
        self.assertEqual(module.check(self.repo), 'registries valid')
        path = self.repo / 'tooling/upstream/seams.json'
        data = json.loads(path.read_text()); data['seams'].append(data['seams'][0]); path.write_text(json.dumps(data))
        with self.assertRaises(AssertionError): module.check(self.repo)
        shutil.copy(ROOT / 'tooling/upstream/seams.json', path)
        with (self.repo / 'tooling/layers.toml').open('a') as f:
            f.write('\n[[layer]]\nid = "other"\npaths = ["tooling/ci/sub"]\ndepends_on = []\n')
        with self.assertRaises(AssertionError): module.check(self.repo)

    def test_historical_removal_with_full_history(self):
        self.git('rm', '-q', 'old'); removal = self.commit('remove')
        (self.repo / 'next').write_text('next'); self.commit('later')
        clone = self.repo.parent / (self.repo.name + '-clone')
        try:
            subprocess.check_call(['git', 'clone', '-q', self.repo.as_uri(), str(clone)])
            for name in ('tooling/upstream/sources.json', 'tooling/upstream/discovery.json', 'tooling/upstream/seams.json', 'tooling/upstream/persistent-removals.json', 'tooling/layers.toml'):
                target = clone / name; target.parent.mkdir(parents=True, exist_ok=True); shutil.copy(ROOT / name, target)
            (clone / 'tooling/upstream/persistent-removals.json').write_text(json.dumps({'schema_version': 1, 'removals': [{'path': 'old', 'commit': removal, 'reason': 'fixture'}]}))
            spec = importlib.util.spec_from_file_location('check_history', ROOT / 'tooling/ci/check.py')
            module = importlib.util.module_from_spec(spec); spec.loader.exec_module(module)
            self.assertEqual(module.check(clone), 'registries valid')
        finally:
            shutil.rmtree(clone, ignore_errors=True)

    def test_forbidden_shared_path(self):
        path = self.repo / 'app/src/main/AndroidManifest.xml'
        path.parent.mkdir(parents=True)
        path.write_text('manifest')
        head = self.commit('shared')
        checker = ROOT / 'tooling/ci/layer.py'
        self.assertNotEqual(self.run_script(checker, self.base, head, 'privacy').returncode, 0)
        self.assertEqual(self.run_script(checker, self.base, head, 'platform').returncode, 0)
        self.assertNotEqual(self.run_script(checker, self.base, head, 'typo').returncode, 0)
        owned = self.repo / 'tooling/ci/example'; owned.parent.mkdir(parents=True); owned.write_text('owned')
        head = self.commit('owned')
        self.assertNotEqual(self.run_script(checker, self.base, head, 'platform').returncode, 0)

    def test_release_changelog_check(self):
        spec = importlib.util.spec_from_file_location('check_changelog', ROOT / 'tooling/ci/check.py')
        module = importlib.util.module_from_spec(spec); spec.loader.exec_module(module)
        gradle = self.repo / 'app/build.gradle.kts'
        gradle.parent.mkdir(parents=True, exist_ok=True)
        gradle.write_text('versionCode = if (collieglotProduction) 5 else 32\nval abiCodes = mapOf("arm64-v8a" to 2)\n')
        with self.assertRaisesRegex(AssertionError, 'missing F-Droid changelog'):
            module.check_release_changelog(self.repo)
        changelog = self.repo / 'fastlane/metadata/android/en-US/changelogs/52.txt'
        changelog.parent.mkdir(parents=True, exist_ok=True)
        changelog.write_text('   \n')
        with self.assertRaisesRegex(AssertionError, 'empty F-Droid changelog'):
            module.check_release_changelog(self.repo)
        changelog.write_text('x' * 501)
        with self.assertRaisesRegex(AssertionError, 'exceeds 500 characters'):
            module.check_release_changelog(self.repo)
        for bad in ('bad\x00char', 'bad\x7fchar', 'bad\x85char'):
            changelog.write_text(bad)
            with self.assertRaisesRegex(AssertionError, 'control characters'):
                module.check_release_changelog(self.repo)
        changelog.write_text('Collieglot 0.4.0 changelog.\n')
        module.check_release_changelog(self.repo)

if __name__ == '__main__': unittest.main()
