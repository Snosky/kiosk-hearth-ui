"""Unit tests for i18n localization validation."""
from __future__ import annotations

import json
import sys
import tempfile
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / "tools"))

from validate_plugin import validate_i18n


class I18nTest(unittest.TestCase):
    def test_repo_i18n_files_match(self) -> None:
        validate_i18n(ROOT / "assets")

    def test_detects_missing_translation_key(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            i18n_dir = Path(tmp) / "i18n"
            i18n_dir.mkdir()
            (i18n_dir / "en.json").write_text(json.dumps({"a": "One", "b": "Two"}), encoding="utf-8")
            (i18n_dir / "fr.json").write_text(json.dumps({"a": "Un"}), encoding="utf-8")
            with self.assertRaises(ValueError):
                validate_i18n(Path(tmp))


if __name__ == "__main__":
    unittest.main()
