#!/usr/bin/env python3
"""Validate the small maintenance registries; reports do not prove behavior."""
import json
import pathlib
import re
import subprocess
import sys
import tomllib
import unicodedata

ROOT = pathlib.Path(__file__).resolve().parents[2]

def check(root=ROOT):
    def load(path):
        return json.loads((root / path).read_text())
    def unique(items):
        ids = [x['id'] for x in items]
        assert all(isinstance(x, str) and x for x in ids) and len(ids) == len(set(ids)), 'duplicate or empty ID'
    sources = load('tooling/upstream/sources.json')
    seams = load('tooling/upstream/seams.json')
    removals = load('tooling/upstream/persistent-removals.json')
    discovery = load('tooling/upstream/discovery.json')
    assert all(x['schema_version'] == 1 for x in (sources, seams, removals, discovery)), 'unknown schema'
    unique(sources['sources']); unique(seams['seams']); unique(discovery['sources'])
    for source in discovery['sources']:
        assert source.get('url', '').startswith('https://') and source.get('ref', '').startswith('refs/') and source.get('role'), 'invalid discovery source'
    for source in sources['sources']:
        assert all(source.get(k) for k in ('id', 'title', 'url', 'kind', 'supports', 'evidence_limit')), 'incomplete source'
        assert source['url'].startswith('https://'), 'source URL must use HTTPS'
    for seam in seams['seams']:
        assert all(seam.get(k) for k in ('id', 'feature', 'owner', 'status', 'upstream_paths', 'symbols_to_confirm', 'implementation_paths', 'contract_version', 'inputs', 'outputs', 'authority', 'permitted_side_effects', 'failure_behavior', 'invariant_ids', 'evidence_case_ids', 'provenance', 'last_reviewed', 'retirement_condition')), 'incomplete seam'
    seen = set()
    for entry in removals['removals']:
        path, commit = entry['path'], entry['commit']
        assert safe(path) and path not in seen and entry.get('reason'), 'invalid removal'
        seen.add(path)
        assert re.fullmatch('[0-9a-f]{40}', commit), 'invalid removal commit'
        assert subprocess.run(['git', '-C', str(root), 'merge-base', '--is-ancestor', commit, 'HEAD']).returncode == 0, 'removal commit is not in history'
        status = subprocess.check_output(['git', '-C', str(root), 'diff-tree', '--root', '--no-commit-id', '--name-status', '-r', commit], text=True).splitlines()
        assert 'D\t' + path in status, 'removal is not backed by history'
    layers = tomllib.loads((root / 'tooling/layers.toml').read_text())
    assert layers['schema_version'] == 1
    unique(layers['layer'])
    ids = {x['id'] for x in layers['layer']}
    owned = []
    for layer in layers['layer']:
        assert set(layer['depends_on']) <= ids and layer['id'] not in layer['depends_on'], 'unknown dependency'
        for path in layer['paths']:
            assert safe(path), 'unsafe path'
            assert not any(path == p or path.startswith(p + '/') or p.startswith(path + '/') for p in owned), 'overlapping ownership'
            owned.append(path)
    def visit(node, stack):
        assert node not in stack, 'dependency cycle'
        for dep in next(x for x in layers['layer'] if x['id'] == node)['depends_on']:
            visit(dep, stack | {node})
    for node in ids: visit(node, set())
    if (root / 'app/build.gradle.kts').is_file():
        check_release_changelog(root)
    return 'registries valid'

def check_release_changelog(root):
    gradle = (root / 'app/build.gradle.kts').read_text()
    code_match = re.search(r'versionCode\s*=\s*if\s*\(\s*collieglotProduction\s*\)\s*(\d+)\s*else\b', gradle)
    assert code_match, 'missing collieglotProduction versionCode in app/build.gradle.kts'
    arm64_match = re.search(r'"arm64-v8a"\s+to\s+(\d+)', gradle)
    abi_offset = int(arm64_match.group(1)) if arm64_match else 2
    version_code = int(code_match.group(1)) * 10 + abi_offset
    changelog = root / f'fastlane/metadata/android/en-US/changelogs/{version_code}.txt'
    assert changelog.is_file(), f'missing F-Droid changelog {changelog.relative_to(root)}'
    text = changelog.read_text(encoding='utf-8').strip()
    assert text, f'empty F-Droid changelog {changelog.relative_to(root)}'
    assert len(text) <= 500, f'F-Droid changelog exceeds 500 characters ({len(text)})'
    assert not any(unicodedata.category(c) == 'Cc' and c not in '\n\r\t' for c in text), 'F-Droid changelog contains control characters'

def safe(path):
    return bool(path) and not path.startswith('/') and all(part not in ('', '.', '..') for part in path.split('/'))

if __name__ == '__main__':
    try:
        print(check())
    except (AssertionError, KeyError, ValueError, OSError, subprocess.CalledProcessError) as e:
        sys.exit('registry error: ' + str(e))
