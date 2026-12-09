"""Unit tests for plugin manifest validation."""
from __future__ import annotations

import json
import sys
import tempfile
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / "tools"))

from plugin_manifest import build_manifest, validate_manifest_data


class ManifestTest(unittest.TestCase):
    def _valid_manifest(self) -> dict:
        return {
            "schemaVersion": 1,
            "apiVersion": 1,
            "id": "hearth-ui",
            "name": "Hearth UI",
            "version": "0.1.0",
            "license": "Apache-2.0",
            "capabilities": ["dashboard.skin", "dashboard.card"],
            "dashboard": {
                "skins": [
                    {
                        "key": "walnut-honey",
                        "name": "Hearth UI - Walnut & Honey",
                        "skin": "skins/walnut-honey.json",
                    }
                ],
                "cards": [
                    {
                        "key": "media-player",
                        "name": "Hearth UI - Media Player",
                        "template": "cards/media-player.json",
                        "settings": [
                            {"key": "entity", "type": "entity", "name": "Player"},
                            {"key": "qr_url", "type": "text", "name": "QR URL"},
                        ],
                    }
                ],
            },
        }

    def test_valid_manifest_passes(self) -> None:
        validate_manifest_data(self._valid_manifest())

    def test_rejects_invalid_card_setting_type(self) -> None:
        data = self._valid_manifest()
        data["dashboard"]["cards"][0]["settings"].append(
            {"key": "bad", "type": "unsupported", "name": "Bad"}
        )
        with self.assertRaises(ValueError):
            validate_manifest_data(data)

    def test_rejects_duplicate_card_keys(self) -> None:
        data = self._valid_manifest()
        data["dashboard"]["cards"].append(dict(data["dashboard"]["cards"][0]))
        with self.assertRaises(ValueError):
            validate_manifest_data(data)

    def test_rejects_card_without_prefix(self) -> None:
        data = self._valid_manifest()
        data["dashboard"]["cards"][0]["name"] = "Media Player"
        with self.assertRaises(ValueError):
            validate_manifest_data(data)

    def test_rejects_skin_without_prefix(self) -> None:
        data = self._valid_manifest()
        data["dashboard"]["skins"][0]["name"] = "Walnut & Honey"
        with self.assertRaises(ValueError):
            validate_manifest_data(data)

    def test_build_manifest_overrides_version(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            path = Path(tmp) / "kiosk-satellite-plugin.json"
            path.write_text(json.dumps(self._valid_manifest()), encoding="utf-8")
            result = json.loads(build_manifest(path, version_override="1.2.3"))
            self.assertEqual(result["version"], "1.2.3")


if __name__ == "__main__":
    unittest.main()
