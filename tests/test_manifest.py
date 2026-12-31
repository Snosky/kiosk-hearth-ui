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
from validate_plugin import validate_plugin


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

    def test_rejects_invalid_card_group(self) -> None:
        data = self._valid_manifest()
        data["dashboard"]["cards"][0]["group"] = "media"
        with self.assertRaises(ValueError):
            validate_manifest_data(data)

    def test_accepts_valid_card_groups(self) -> None:
        for group in ("controls", "information", "layout"):
            data = self._valid_manifest()
            data["dashboard"]["cards"][0]["group"] = group
            validate_manifest_data(data)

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

    def test_valid_commands_pass(self) -> None:
        data = self._valid_manifest()
        data["commands"] = [
            {"id": "openDropdown", "title": "Open dropdown picker"},
            {"id": "closeModal2", "title": "Close active modal"},
        ]
        validate_manifest_data(data)

    def test_rejects_invalid_command_id(self) -> None:
        for bad_id in ("open_dropdown", "open-dropdown", "OpenDropdown", "1open"):
            data = self._valid_manifest()
            data["commands"] = [{"id": bad_id, "title": "Open dropdown"}]
            with self.assertRaises(ValueError, msg=f"Expected failure for command id '{bad_id}'"):
                validate_manifest_data(data)

    def test_rejects_duplicate_command_ids(self) -> None:
        data = self._valid_manifest()
        data["commands"] = [
            {"id": "openDropdown", "title": "First"},
            {"id": "openDropdown", "title": "Duplicate"},
        ]
        with self.assertRaises(ValueError):
            validate_manifest_data(data)

    def test_rejects_command_without_title(self) -> None:
        data = self._valid_manifest()
        data["commands"] = [{"id": "openDropdown", "title": "  "}]
        with self.assertRaises(ValueError):
            validate_manifest_data(data)

    def test_rejects_card_referencing_undeclared_plugin_command(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            (root / "assets" / "skins").mkdir(parents=True)
            (root / "assets" / "cards").mkdir(parents=True)
            (root / "assets" / "skins" / "walnut-honey.json").write_text("{}", encoding="utf-8")
            (root / "assets" / "cards" / "media-player.json").write_text(
                json.dumps(
                    {
                        "type": "box",
                        "tap": {
                            "action": "navigate",
                            "navigation_path": "='ks://plugin/hearth-ui/openDropdown/' + (entity.id ?? '_')",
                        },
                    }
                ),
                encoding="utf-8",
            )
            manifest = self._valid_manifest()
            (root / "kiosk-satellite-plugin.json").write_text(json.dumps(manifest), encoding="utf-8")

            with self.assertRaisesRegex(ValueError, "undeclared plugin command 'openDropdown'"):
                validate_plugin(root)

            manifest["commands"] = [{"id": "openDropdown", "title": "Open dropdown picker"}]
            (root / "kiosk-satellite-plugin.json").write_text(json.dumps(manifest), encoding="utf-8")
            validate_plugin(root)

    def test_valid_list_card_setting_passes(self) -> None:
        data = self._valid_manifest()
        data["dashboard"]["cards"][0]["settings"].append(
            {
                "key": "openings",
                "type": "list",
                "name": "Opening sensors",
                "maxItems": 24,
                "fields": [
                    {"key": "entity", "type": "entity", "title": "Sensor", "domains": ["binary_sensor"]},
                    {"key": "label", "type": "string", "title": "Label"},
                ],
            }
        )
        validate_manifest_data(data)

    def test_rejects_invalid_list_card_setting(self) -> None:
        data = self._valid_manifest()
        data["dashboard"]["cards"][0]["settings"].append(
            {"key": "openings", "type": "list", "name": "Opening sensors", "maxItems": 64, "fields": [{"key": "a", "type": "string"}]}
        )
        with self.assertRaises(ValueError):
            validate_manifest_data(data)

        data = self._valid_manifest()
        data["dashboard"]["cards"][0]["settings"].append(
            {"key": "openings", "type": "list", "name": "Opening sensors", "fields": [{"key": "a", "type": "list"}]}
        )
        with self.assertRaises(ValueError):
            validate_manifest_data(data)

    def test_validates_card_popup_template(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            (root / "assets" / "skins").mkdir(parents=True)
            (root / "assets" / "cards").mkdir(parents=True)
            (root / "assets" / "skins" / "walnut-honey.json").write_text("{}", encoding="utf-8")
            (root / "assets" / "cards" / "media-player.json").write_text("{}", encoding="utf-8")
            manifest = self._valid_manifest()
            manifest["dashboard"]["cards"][0]["popup"] = {"template": "cards/missing-popup.json"}
            (root / "kiosk-satellite-plugin.json").write_text(json.dumps(manifest), encoding="utf-8")
            with self.assertRaisesRegex(ValueError, "Missing card popup template"):
                validate_plugin(root)

            (root / "assets" / "cards" / "missing-popup.json").write_text("{}", encoding="utf-8")
            validate_plugin(root)

    def test_accepts_template_and_entities_card_setting_types(self) -> None:
        data = self._valid_manifest()
        data["dashboard"]["cards"][0]["settings"].extend(
            [
                {"key": "content", "type": "template", "name": "Content"},
                {"key": "targets", "type": "entities", "name": "Targets"},
            ]
        )
        validate_manifest_data(data)

    def test_rejects_more_than_max_cards_or_max_card_settings(self) -> None:
        data = self._valid_manifest()
        data["dashboard"]["cards"] = [
            {
                "key": f"card-{i}",
                "name": f"Hearth UI - Card {i}",
                "template": "cards/media-player.json",
            }
            for i in range(17)
        ]
        with self.assertRaisesRegex(ValueError, "at most 16"):
            validate_manifest_data(data)

        data = self._valid_manifest()
        data["dashboard"]["cards"][0]["settings"] = [
            {"key": f"s_{i}", "type": "text", "name": f"Setting {i}"} for i in range(25)
        ]
        with self.assertRaisesRegex(ValueError, "limit of 24"):
            validate_manifest_data(data)

    def test_rejects_card_description_exceeding_120_chars(self) -> None:
        data = self._valid_manifest()
        data["dashboard"]["cards"][0]["description"] = "x" * 121
        with self.assertRaisesRegex(ValueError, "120 characters"):
            validate_manifest_data(data)

    def test_rejects_manifest_exceeding_32kb_limit(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            path = Path(tmp) / "kiosk-satellite-plugin.json"
            data = self._valid_manifest()
            data["description"] = "x" * 33000
            path.write_text(json.dumps(data), encoding="utf-8")
            with self.assertRaisesRegex(ValueError, "32 KB"):
                build_manifest(path)


    def test_accepts_dashboard_templates_and_visualizer_capability(self) -> None:
        data = self._valid_manifest()
        data["minAppVersion"] = "2026.12.45"
        data["capabilities"].extend(["dashboard.template", "visualizer"])
        data["dashboard"]["templates"] = [
            {
                "key": "hearth-tablet",
                "name": "Hearth UI - Tablet",
                "description": "Warm Bento tablet layout.",
                "template": "templates/hearth-tablet.json",
                "preview": "templates/hearth-tablet.png",
                "skin": "walnut-honey",
            }
        ]
        validate_manifest_data(data)

    def test_rejects_visualizer_or_voice_match_with_old_min_app_version(self) -> None:
        data = self._valid_manifest()
        data["minAppVersion"] = "2026.12.12"
        data["capabilities"].append("visualizer")
        with self.assertRaisesRegex(ValueError, "2026.12.45"):
            validate_manifest_data(data)

        data = self._valid_manifest()
        data["minAppVersion"] = "2026.12.19"
        data["capabilities"].extend(["host.read", "voice.match"])
        with self.assertRaisesRegex(ValueError, "2026.12.20"):
            validate_manifest_data(data)

    def test_rejects_template_referencing_unknown_skin(self) -> None:
        data = self._valid_manifest()
        data["minAppVersion"] = "2026.12.45"
        data["capabilities"].append("dashboard.template")
        data["dashboard"]["templates"] = [
            {
                "key": "hearth-tablet",
                "name": "Hearth UI - Tablet",
                "template": "templates/hearth-tablet.json",
                "skin": "missing-skin",
            }
        ]
        with self.assertRaisesRegex(ValueError, "unknown skin"):
            validate_manifest_data(data)


if __name__ == "__main__":
    unittest.main()
