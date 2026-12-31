"""Catch additions, removals and replacements independently of the rendering tests."""
import hashlib
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]


class Illustrations(unittest.TestCase):
    def test_shared_art_inventory(self):
        expected = (ROOT / 'tests/illustrations.sha256').read_text().splitlines()
        actual = [f'{hashlib.sha256(path.read_bytes()).hexdigest()}  {path.relative_to(ROOT)}'
                  for path in sorted((ROOT / 'assets/ui').rglob('*')) if path.is_file() and path.name != '.DS_Store']
        self.assertListEqual(expected, actual, 'Shared artwork changed. Follow docs/illustrations.md.')
