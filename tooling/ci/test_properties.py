import json
import os
import pathlib
import tempfile
import unittest

import check


class SplitMix64:
    def __init__(self, seed: int) -> None:
        self.state = seed & 0xFFFFFFFFFFFFFFFF

    def next_u64(self) -> int:
        self.state = (self.state + 0x9E3779B97F4A7C15) & 0xFFFFFFFFFFFFFFFF
        z = self.state
        z = ((z ^ (z >> 30)) * 0xBF58476D1CE4E5B9) & 0xFFFFFFFFFFFFFFFF
        z = ((z ^ (z >> 27)) * 0x94D049BB133111EB) & 0xFFFFFFFFFFFFFFFF
        return (z ^ (z >> 31)) & 0xFFFFFFFFFFFFFFFF

    def randrange(self, bound: int) -> int:
        return self.next_u64() % bound


def property_config() -> tuple[int, int]:
    seed = int(os.environ.get('COLLIE_PROPERTY_SEED', '20261216'))
    runs = max(1, int(os.environ.get('COLLIE_PROPERTY_RUNS', '300')))
    return seed, runs


def _write_minimal_registries(root: pathlib.Path, layers_toml: str) -> None:
    up = root / 'tooling' / 'upstream'
    up.mkdir(parents=True, exist_ok=True)
    (up / 'sources.json').write_text(json.dumps({'schema_version': 1, 'sources': []}))
    (up / 'seams.json').write_text(json.dumps({'schema_version': 1, 'seams': []}))
    (up / 'persistent-removals.json').write_text(
        json.dumps({'schema_version': 1, 'removals': []})
    )
    (up / 'discovery.json').write_text(json.dumps({'schema_version': 1, 'sources': []}))
    (root / 'tooling' / 'layers.toml').write_text(layers_toml)


class RegistryPropertyTests(unittest.TestCase):
    def test_safe_path_invariant(self) -> None:
        seed, runs = property_config()
        rng = SplitMix64(seed)
        alphabet = 'abcdefghijklmnopqrstuvwxyz0123456789_-'

        def gen_segment() -> str:
            length = 1 + rng.randrange(8)
            return ''.join(alphabet[rng.randrange(len(alphabet))] for _ in range(length))

        for case in range(runs):
            depth = 1 + rng.randrange(4)
            parts = [gen_segment() for _ in range(depth)]
            good = '/'.join(parts)
            self.assertTrue(
                check.safe(good),
                f'seed={seed} case={case}: clean path rejected: {good!r}',
            )

            mode = case % 5
            if mode == 0:
                bad = '/' + good
            elif mode == 1:
                bad = good + '/'
            elif mode == 2:
                bad = '/'.join(parts[:1] + ['..'] + parts[1:])
            elif mode == 3:
                bad = '/'.join(parts[:1] + ['.'] + parts[1:])
            else:
                bad = parts[0] + '//' + (parts[1] if len(parts) > 1 else 'x')
            self.assertFalse(
                check.safe(bad),
                f'seed={seed} case={case}: unsafe path accepted: {bad!r}',
            )

    def test_layer_ownership_and_dag_invariants(self) -> None:
        seed, runs = property_config()
        rng = SplitMix64(seed + 1)
        # Cap filesystem-backed cases when COLLIE_PROPERTY_RUNS is high so runs stay fast.
        fs_runs = min(runs, 500)

        with tempfile.TemporaryDirectory() as tmp:
            root = pathlib.Path(tmp)
            for case in range(fs_runs):
                n = 2 + rng.randrange(5)
                # Valid DAG with disjoint prefix paths (note sibling prefix safety: dir_0 vs dir_00).
                blocks = ['schema_version = 1\n']
                for i in range(n):
                    deps = [f'"l{j}"' for j in range(i) if rng.randrange(3) == 0]
                    path_suffix = '0' * (i + 1)
                    blocks.append(
                        f'[[layer]]\nid = "l{i}"\ndepends_on = [{", ".join(deps)}]\npaths = ["dir_{path_suffix}"]\n'
                    )
                _write_minimal_registries(root, '\n'.join(blocks))
                self.assertEqual(
                    check.check(root),
                    'registries valid',
                    f'seed={seed} case={case}: valid DAG rejected',
                )

                # Overlapping ownership must always fail regardless of declaration order.
                overlap_first = case % 2 == 0
                p1, p2 = ('shared/sub', 'shared') if overlap_first else ('shared', 'shared/sub')
                overlap_toml = (
                    'schema_version = 1\n'
                    f'[[layer]]\nid = "a"\ndepends_on = []\npaths = ["{p1}"]\n'
                    f'[[layer]]\nid = "b"\ndepends_on = []\npaths = ["{p2}"]\n'
                )
                _write_minimal_registries(root, overlap_toml)
                with self.assertRaises(AssertionError, msg=f'seed={seed} case={case}: overlap accepted'):
                    check.check(root)

                # Cycle in dependencies must always fail.
                k = 2 + rng.randrange(3)
                cycle_blocks = ['schema_version = 1\n']
                for i in range(k):
                    nxt = (i + 1) % k
                    cycle_blocks.append(
                        f'[[layer]]\nid = "c{i}"\ndepends_on = ["c{nxt}"]\npaths = ["p{i}"]\n'
                    )
                _write_minimal_registries(root, '\n'.join(cycle_blocks))
                with self.assertRaises(AssertionError, msg=f'seed={seed} case={case}: cycle accepted'):
                    check.check(root)


if __name__ == '__main__':
    unittest.main()
