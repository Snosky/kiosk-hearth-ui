"""Unit tests for plugin asset discovery, size limits, and card template contracts."""
from __future__ import annotations

import json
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

    def test_skin_tile_and_button_honor_icon_color_and_color_rules(self) -> None:
        for name in ("hearth-tile.json", "hearth-button.json"):
            tpl = json.loads((ROOT / "assets" / "cards" / name).read_text(encoding="utf-8"))
            let_block = tpl.get("let", {})
            self.assertIn("cfg_color", let_block, f"{name} must resolve explicit icon color")
            self.assertIn("rule_color", let_block, f"{name} must resolve color_rules icon color")
            self.assertIn("accent", let_block, f"{name} must expose resolved accent color")
            self.assertIn("is_colored", let_block, f"{name} must expose is_colored flag")
            raw = json.dumps(tpl)
            self.assertIn("config.icon_color", raw)
            self.assertIn("config.color", raw)
            self.assertIn("config.color_rules", raw)
            self.assertIn("color(cfg_color_raw)", raw)
            self.assertIn("=is_colored ? accent : skin.muted", raw)

    def test_skin_heading_honors_custom_icon_color(self) -> None:
        tpl = json.loads((ROOT / "assets" / "cards" / "hearth-heading.json").read_text(encoding="utf-8"))
        let_block = tpl.get("let", {})
        self.assertIn("icon_color", let_block)
        raw = json.dumps(tpl)
        self.assertIn("config.icon_color", raw)
        self.assertIn("config.color", raw)
        self.assertIn("color(cfg_color_raw)", raw)
        self.assertIn('"color": "=icon_color"', raw)

    def test_alarm_keypad_uses_fit_list_items_for_openings(self) -> None:
        tpl = json.loads((ROOT / "assets" / "cards" / "hearth-alarm-keypad.json").read_text(encoding="utf-8"))
        self.assertIn("open_names", tpl.get("let", {}))
        raw = json.dumps(tpl)
        self.assertIn('"items": "=open_names"', raw)
        self.assertIn('"more": "=\'+\' + rest"', raw)
        self.assertIn("alarmKeypadAction", raw)
        self.assertIn("config.show_header", raw)
        self.assertIn("config.show_arm_modes", raw)
        self.assertIn("config.show_pause", raw)
        self.assertIn("config.show_openings", raw)

    def test_clock_weather_supports_show_seconds(self) -> None:
        raw = (ROOT / "assets" / "cards" / "hearth-clock-weather.json").read_text(encoding="utf-8")
        self.assertIn("config.show_seconds", raw)
        self.assertIn("data.clock.time24Sec", raw)
        self.assertIn("data.clock.time12Sec", raw)
        self.assertIn("data.clock.timeSec", raw)

    def test_cards_delegate_text_scale_to_native_dashboards(self) -> None:
        manifest = json.loads((ROOT / "kiosk-satellite-plugin.json").read_text(encoding="utf-8"))
        cards_by_key = {card["key"]: card for card in manifest["dashboard"]["cards"]}
        for key, filename in (
            ("clock-weather", "hearth-clock-weather.json"),
            ("alarm-keypad", "hearth-alarm-keypad.json"),
            ("agenda", "hearth-agenda.json"),
        ):
            setting_keys = {s["key"] for s in cards_by_key[key].get("settings", [])}
            self.assertNotIn("font_scale", setting_keys, f"{key} should rely on native text_scale")
            raw = (ROOT / "assets" / "cards" / filename).read_text(encoding="utf-8")
            self.assertNotIn("config.font_scale", raw, f"{filename} should not read config.font_scale")

    def test_button_card_delegates_scales_and_centers_horizontal(self) -> None:
        manifest = json.loads((ROOT / "kiosk-satellite-plugin.json").read_text(encoding="utf-8"))
        cards_by_key = {card["key"]: card for card in manifest["dashboard"]["cards"]}
        setting_keys = {s["key"] for s in cards_by_key["button"].get("settings", [])}
        for removed in ("icon_size", "title_size", "state_size"):
            self.assertNotIn(removed, setting_keys, f"button should delegate {removed} to native scales")

        raw = (ROOT / "assets" / "cards" / "hearth-button-card.json").read_text(encoding="utf-8")
        tpl = json.loads(raw)
        for removed in ("config.icon_size", "config.title_size", "config.state_size", "icon_fill", "icon_border"):
            self.assertNotIn(removed, raw)
        for token in ("size.disc", "size.name", "size.state"):
            self.assertIn(token, raw)

        horiz_col = tpl["child"]["child"]["children"][1]
        horiz_row = horiz_col["children"][0]
        self.assertEqual(horiz_row.get("type"), "row")
        self.assertEqual(horiz_row.get("justify"), "=t_align")
        text_col = horiz_row["children"][1]
        self.assertEqual(text_col.get("type"), "column")
        self.assertNotIn("flex", text_col)
        self.assertEqual(text_col.get("align"), "=t_align")

    def test_agenda_supports_per_card_calendar_selection(self) -> None:
        manifest = json.loads((ROOT / "kiosk-satellite-plugin.json").read_text(encoding="utf-8"))
        global_keys = {s["key"] for s in manifest.get("settings", [])}
        self.assertNotIn("agendaExtraCalendars", global_keys)
        self.assertNotIn("agendaExcludedCalendars", global_keys)
        cards_by_key = {card["key"]: card for card in manifest["dashboard"]["cards"]}
        agenda_settings = {s["key"]: s for s in cards_by_key["agenda"].get("settings", [])}
        self.assertIn("calendars", agenda_settings)
        self.assertNotIn("navigation_path", agenda_settings)
        cal_setting = agenda_settings["calendars"]
        self.assertEqual(cal_setting["type"], "entities")
        self.assertEqual(cal_setting.get("domains"), ["calendar"])

        tpl = json.loads((ROOT / "assets" / "cards" / "hearth-agenda.json").read_text(encoding="utf-8"))
        self.assertEqual(
            tpl.get("tap"),
            {"action": "navigate", "navigation_path": "ks://calendar/week"},
        )
        let_block = tpl.get("let", {})
        for key in (
            "sel_cals",
            "has_filter",
            "raw_events",
            "filtered_events",
            "visible_events",
            "total_count",
            "overflow_count",
        ):
            self.assertIn(key, let_block)
        raw = json.dumps(tpl)
        self.assertIn("config.calendars", raw)
        self.assertIn("contains(sel_cals, ev.entity)", raw)
        self.assertIn("slice(filtered_events, 0, 5)", raw)
        self.assertIn('"type": "repeat"', raw)
        self.assertIn("data.agenda.events", raw)
        self.assertIn("data.agenda.todayEvents", raw)
        self.assertIn("ev.entity", raw)

    def test_button_bar_card_structure(self) -> None:
        manifest = json.loads((ROOT / "kiosk-satellite-plugin.json").read_text(encoding="utf-8"))
        cards_by_key = {card["key"]: card for card in manifest["dashboard"]["cards"]}
        self.assertIn("button-bar", cards_by_key)
        setting_keys = {s["key"] for s in cards_by_key["button-bar"].get("settings", [])}
        for key in ("surface_style", "layout", "buttons", "button_height", "button_radius", "gap", "padding"):
            self.assertIn(key, setting_keys)

        raw = (ROOT / "assets" / "cards" / "hearth-button-bar.json").read_text(encoding="utf-8")
        tpl = json.loads(raw)
        self.assertEqual(tpl.get("fill"), "transparent")
        for token in ("g1", "g2", "g3", "g4", "buttonBarTap", '"type": "repeat"', "direction"):
            self.assertIn(token, raw)

    def test_media_player_card_structure(self) -> None:
        manifest = json.loads((ROOT / "kiosk-satellite-plugin.json").read_text(encoding="utf-8"))
        cards_by_key = {card["key"]: card for card in manifest["dashboard"]["cards"]}
        self.assertIn("media-player", cards_by_key)
        setting_keys = {s["key"] for s in cards_by_key["media-player"].get("settings", [])}
        for key in (
            "entity",
            "title",
            "icon",
            "layout",
            "show_artwork",
            "artwork_bg",
            "show_progress",
            "show_controls",
            "show_volume",
            "volume_min",
            "volume_max",
            "show_power",
            "show_title",
            "show_source",
            "padding",
        ):
            self.assertIn(key, setting_keys)

        raw = (ROOT / "assets" / "cards" / "hearth-media-player.json").read_text(encoding="utf-8")
        tpl = json.loads(raw)
        self.assertEqual(tpl.get("fill"), "transparent")
        self.assertIn("color(skin.dark ?", raw)
        self.assertIn('"type": "slider"', raw)
        self.assertIn('"src": "=artwork_url"', raw)
        self.assertNotIn('"source": "=artwork_url"', raw)
        self.assertIn('"height": 18', raw)
        self.assertIn('"justify": "between"', raw)
        self.assertNotIn('"space-between"', raw)
        self.assertIn("player.progress", raw)
        self.assertIn("config.artwork_bg", raw)
        self.assertIn('"blur": 10', raw)
        self.assertIn("config.show_title", raw)
        for service in (
            "media_player.media_play_pause",
            "media_player.media_previous_track",
            "media_player.media_next_track",
            "media_player.volume_set",
            "media_player.volume_mute",
            "media_player.toggle",
        ):
            self.assertIn(service, raw)

        def iter_strings(node):
            if isinstance(node, str):
                yield node
            elif isinstance(node, dict):
                for val in node.values():
                    yield from iter_strings(val)
            elif isinstance(node, list):
                for item in node:
                    yield from iter_strings(item)

        for text in iter_strings(tpl):
            if text.startswith("="):
                depth = 0
                for ch in text:
                    if ch == "(":
                        depth += 1
                    elif ch == ")":
                        depth -= 1
                        self.assertGreaterEqual(depth, 0, f"Unbalanced ')' in hearth-media-player.json: {text}")
                self.assertEqual(depth, 0, f"Unbalanced '(' in hearth-media-player.json: {text}")

    def test_customizable_cards_support_semantic_variants_and_typography(self) -> None:
        expected_cards = {
            "tile": ("hearth-tile-card.json", ["config.show_progress", "config.layout"]),
            "button": ("hearth-button-card.json", ["config.show_state", "config.layout"]),
            "heading": ("hearth-heading-card.json", ["config.surface_style", "config.badge"]),
            "sensor": ("hearth-sensor.json", ["config.show_bar", "config.decimals", "config.show_unit"]),
            "text-template": ("hearth-text-template.json", ["config.content", "config.body_size"]),
        }
        manifest = json.loads((ROOT / "kiosk-satellite-plugin.json").read_text(encoding="utf-8"))
        cards_by_key = {card["key"]: card for card in manifest["dashboard"]["cards"]}

        def iter_strings(node):
            if isinstance(node, str):
                yield node
            elif isinstance(node, dict):
                for val in node.values():
                    yield from iter_strings(val)
            elif isinstance(node, list):
                for item in node:
                    yield from iter_strings(item)

        for key, (filename, specific_tokens) in expected_cards.items():
            self.assertIn(key, cards_by_key, f"Missing card '{key}' in manifest")
            card = cards_by_key[key]
            setting_keys = {s["key"] for s in card.get("settings", [])}
            self.assertLessEqual(len(card.get("settings", [])), 24)
            for common in (
                "color_variant",
                "state_colors",
                "text_align",
                "vertical_align",
                "text_weight",
                "max_lines",
                "line_height",
                "letter_spacing",
                "padding",
            ):
                self.assertIn(common, setting_keys, f"Card '{key}' missing setting '{common}'")

            tpl_path = ROOT / "assets" / "cards" / filename
            raw = tpl_path.read_text(encoding="utf-8")
            tpl = json.loads(raw)
            let_block = tpl.get("let", {})
            for let_key in (
                "matched_rule",
                "raw_v",
                "is_solid",
                "base_v",
                "is_tinted",
                "tone",
                "on_solid",
                "card_fill",
                "card_border",
            ):
                self.assertIn(let_key, let_block, f"{filename} missing let.{let_key}")

            self.assertEqual(
                tpl.get("fill"),
                "transparent",
                f"{filename} root wrapper with let must keep static fill and style its child",
            )
            self.assertIn("color(skin.dark ?", raw, f"{filename} must wrap hex literals in color(...)")

            for variant in ("success", "warning", "danger", "info", "plum", "primary", "muted", "solid"):
                self.assertIn(f"'{variant}'", raw, f"{filename} missing semantic variant '{variant}'")

            for token in specific_tokens:
                self.assertIn(token, raw, f"{filename} missing expected token '{token}'")

            for text in iter_strings(tpl):
                if text.startswith("="):
                    depth = 0
                    for ch in text:
                        if ch == "(":
                            depth += 1
                        elif ch == ")":
                            depth -= 1
                            self.assertGreaterEqual(depth, 0, f"Unbalanced ')' in {filename}: {text}")
                    self.assertEqual(depth, 0, f"Unbalanced '(' in {filename}: {text}")


    def test_qr_code_card_supports_auto_generation(self) -> None:
        manifest = json.loads((ROOT / "kiosk-satellite-plugin.json").read_text(encoding="utf-8"))
        cards_by_key = {card["key"]: card for card in manifest["dashboard"]["cards"]}
        self.assertIn("qr-code", cards_by_key)
        setting_keys = {s["key"] for s in cards_by_key["qr-code"].get("settings", [])}
        for key in (
            "content",
            "layout",
            "title",
            "subtitle",
            "image_entity",
            "image_url",
            "qr_size",
            "show_frame",
            "padding",
        ):
            self.assertIn(key, setting_keys)

        raw = (ROOT / "assets" / "cards" / "hearth-qr-code.json").read_text(encoding="utf-8")
        tpl = json.loads(raw)
        self.assertEqual(tpl.get("fill"), "transparent")
        self.assertIn('"type": "texture"', raw)
        self.assertIn('"renderer": "qr_code"', raw)
        self.assertIn('"fg_color": "=skin.primary"', raw)
        self.assertIn('"type": "image"', raw)
        self.assertIn("is_horiz", raw)
        self.assertIn("has_header", raw)

        def iter_strings(node):
            if isinstance(node, str):
                yield node
            elif isinstance(node, dict):
                for val in node.values():
                    yield from iter_strings(val)
            elif isinstance(node, list):
                for item in node:
                    yield from iter_strings(item)

        for text in iter_strings(tpl):
            if text.startswith("="):
                depth = 0
                for ch in text:
                    if ch == "(":
                        depth += 1
                    elif ch == ")":
                        depth -= 1
                        self.assertGreaterEqual(depth, 0, f"Unbalanced ')' in hearth-qr-code.json: {text}")
                self.assertEqual(depth, 0, f"Unbalanced '(' in hearth-qr-code.json: {text}")


    def test_2026_12_45_features_and_templates(self) -> None:
        manifest = json.loads((ROOT / "kiosk-satellite-plugin.json").read_text(encoding="utf-8"))
        self.assertEqual(manifest.get("minAppVersion"), "2026.12.45")
        self.assertIn("visualizer", manifest.get("capabilities", []))
        self.assertIn("dashboard.template", manifest.get("capabilities", []))

        templates = {t["key"]: t for t in manifest.get("dashboard", {}).get("templates", [])}
        for key in ("hearth-tablet", "hearth-compact"):
            self.assertIn(key, templates)
            tpl_file = ROOT / "assets" / templates[key]["template"]
            preview_file = ROOT / "assets" / templates[key]["preview"]
            self.assertTrue(tpl_file.is_file())
            self.assertTrue(preview_file.is_file())
            tpl_data = json.loads(tpl_file.read_text(encoding="utf-8"))
            self.assertIn("slots", tpl_data)
            self.assertIn("views", tpl_data)

        for thumb in ("ember-bars.png", "organic-wave.png"):
            thumb_path = ROOT / "assets" / "visualizers" / thumb
            self.assertTrue(thumb_path.is_file())
            self.assertLessEqual(thumb_path.stat().st_size, 256 * 1024)

        tile_raw = (ROOT / "assets" / "cards" / "hearth-tile.json").read_text(encoding="utf-8")
        for token in ("config.show_name", "config.icon_scale", "config.vertical", "config.layout", "size.pad"):
            self.assertIn(token, tile_raw)

        btn_raw = (ROOT / "assets" / "cards" / "hearth-button.json").read_text(encoding="utf-8")
        for token in ("config.show_icon", "config.show_name", "config.show_state", "config.icon_scale", "config.layout"):
            self.assertIn(token, btn_raw)

        heading_raw = (ROOT / "assets" / "cards" / "hearth-heading.json").read_text(encoding="utf-8")
        self.assertIn("config.alignment", heading_raw)

        clock_raw = (ROOT / "assets" / "cards" / "hearth-clock-weather.json").read_text(encoding="utf-8")
        self.assertIn("config.clock_font", clock_raw)
        self.assertIn('"font":', clock_raw)

        agenda_raw = (ROOT / "assets" / "cards" / "hearth-agenda.json").read_text(encoding="utf-8")
        self.assertIn("ev.hidden != true", agenda_raw)
        self.assertIn("find(calendars ?? []", agenda_raw)

        media_raw = (ROOT / "assets" / "cards" / "hearth-media-player.json").read_text(encoding="utf-8")
        self.assertIn("use_kiosk", media_raw)
        self.assertIn('"action": "player"', media_raw)
        self.assertIn("app_or_src", media_raw)

    def test_no_card_template_uses_expressions_inside_padding_or_margin_arrays(self) -> None:
        def check(node, filename: str) -> None:
            if isinstance(node, dict):
                for key, val in node.items():
                    if key in ("padding", "margin") and isinstance(val, list):
                        for elem in val:
                            self.assertFalse(
                                isinstance(elem, str) and elem.startswith("="),
                                f"{filename} uses unsupported expression {elem!r} inside {key} array",
                            )
                    check(val, filename)
            elif isinstance(node, list):
                for item in node:
                    check(item, filename)

        for tpl_path in sorted((ROOT / "assets" / "cards").glob("*.json")):
            check(json.loads(tpl_path.read_text(encoding="utf-8")), tpl_path.name)

    def test_auto_height_cards_avoid_unbounded_all_positioned_stacks(self) -> None:
        manifest = json.loads((ROOT / "kiosk-satellite-plugin.json").read_text(encoding="utf-8"))

        def has_fixed_height(node: dict) -> bool:
            return isinstance(node.get("height"), (int, float))

        def check(node, card_key: str, bounded_height: bool = False) -> None:
            if isinstance(node, dict):
                local_bounded = bounded_height or has_fixed_height(node)
                if node.get("type") == "stack" and not local_bounded:
                    children = [ch for ch in node.get("children", []) if isinstance(ch, dict)]
                    if children and all("position" in ch for ch in children):
                        self.fail(
                            f"Auto-height card '{card_key}' has an unbounded stack where every child uses 'position'"
                        )
                for key in ("child", "children", "template"):
                    if key in node:
                        check(node[key], card_key, local_bounded)
            elif isinstance(node, list):
                for item in node:
                    check(item, card_key, bounded_height)

        for card in manifest.get("dashboard", {}).get("cards", []):
            if card.get("size", {}).get("rows") == "auto":
                tpl = json.loads((ROOT / "assets" / card["template"]).read_text(encoding="utf-8"))
                check(tpl, card["key"])


if __name__ == "__main__":
    unittest.main()
