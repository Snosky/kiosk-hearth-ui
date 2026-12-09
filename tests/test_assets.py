"""Unit tests for plugin asset discovery and size limits."""
from __future__ import annotations

import sys
import tempfile
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / "tools"))

from plugin_assets import MAX_PACKAGE_BYTES, asset_files


class AssetsTest(unittest.TestCase):
    def test_collects_relative_asset_paths(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            (root / "assets" / "i18n").mkdir(parents=True)
            (root / "assets" / "i18n" / "en.json").write_text("{}", encoding="utf-8")
            files = asset_files(root)
            self.assertEqual([name for name, _ in files], ["assets/i18n/en.json"])

    def test_rejects_assets_exceeding_max_size(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            (root / "assets").mkdir()
            (root / "assets" / "large.bin").write_bytes(b"0" * (MAX_PACKAGE_BYTES + 1))
            with self.assertRaises(ValueError):
                asset_files(root)


if __name__ == "__main__":
    unittest.main()
