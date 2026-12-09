#!/usr/bin/env python3
"""Validate Hearth UI manifest, referenced assets, and i18n key parity."""
from __future__ import annotations

import json
import sys
from pathlib import Path
from typing import Any

sys.path.insert(0, str(Path(__file__).resolve().parent))
from plugin_assets import asset_files
from plugin_manifest import build_manifest


def _flatten_keys(data: dict[str, Any], prefix: str = "") -> set[str]:
    keys: set[str] = set()
    for key, value in data.items():
        full = f"{prefix}.{key}" if prefix else key
        if isinstance(value, dict):
            keys |= _flatten_keys(value, full)
        else:
            if not isinstance(value, str) or not value.strip():
                raise ValueError(f"i18n key '{full}' must be a non-empty string")
            keys.add(full)
    return keys


def validate_i18n(assets_dir: Path) -> None:
    """Verify all locale JSON files under `assets/i18n/` share identical keys."""
    i18n_dir = assets_dir / "i18n"
    if not i18n_dir.is_dir():
        return
    locale_files = sorted(i18n_dir.glob("*.json"))
    if not locale_files:
        return

    baseline_name = locale_files[0].name
    baseline_keys = _flatten_keys(json.loads(locale_files[0].read_text(encoding="utf-8")))
    for locale_file in locale_files[1:]:
        keys = _flatten_keys(json.loads(locale_file.read_text(encoding="utf-8")))
        missing = baseline_keys - keys
        extra = keys - baseline_keys
        if missing or extra:
            raise ValueError(
                f"i18n mismatch in {locale_file.name} vs {baseline_name}: "
                f"missing={sorted(missing)}, extra={sorted(extra)}"
            )


def validate_plugin(plugin_root: Path) -> None:
    """Validate plugin manifest, assets, referenced files, and i18n."""
    manifest = json.loads(build_manifest(plugin_root / "kiosk-satellite-plugin.json"))
    assets_dir = plugin_root / "assets"
    asset_files(plugin_root)

    for thumb_key in ("icon", "voiceSkinThumbnail"):
        thumb_ref = manifest.get(thumb_key)
        if thumb_ref and not (assets_dir / thumb_ref).is_file():
            raise ValueError(f"Missing {thumb_key} asset: assets/{thumb_ref}")

    dashboard = manifest.get("dashboard", {})
    for skin in dashboard.get("skins", []):
        for ref in [skin.get("skin"), *skin.get("fonts", [])]:
            if ref and not (assets_dir / ref).is_file():
                raise ValueError(f"Missing skin asset: assets/{ref}")
        skin_ref = skin.get("skin")
        if skin_ref:
            skin_data = json.loads((assets_dir / skin_ref).read_text(encoding="utf-8"))
            for card_role, card_tpl in skin_data.get("cards", {}).items():
                if not isinstance(card_tpl, str) or not (assets_dir / card_tpl).is_file():
                    raise ValueError(
                        f"Missing skin card template '{card_role}' in {skin_ref}: assets/{card_tpl}"
                    )

    for card in dashboard.get("cards", []):
        tpl = card.get("template")
        if tpl and not (assets_dir / tpl).is_file():
            raise ValueError(f"Missing card template: assets/{tpl}")

    validate_i18n(assets_dir)


if __name__ == "__main__":
    root = Path(__file__).resolve().parents[1]
    validate_plugin(root)
    print("Plugin validation passed.")
