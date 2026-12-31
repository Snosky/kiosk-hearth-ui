#!/usr/bin/env python3
"""Validate Hearth UI manifest, referenced assets, and i18n key parity."""
from __future__ import annotations

import json
import re
import sys
from pathlib import Path
from typing import Any

sys.path.insert(0, str(Path(__file__).resolve().parent))
from plugin_assets import asset_files
from plugin_manifest import build_manifest


MAX_CARD_TEMPLATE_BYTES = 64 * 1024
MAX_DASHBOARD_TEMPLATE_BYTES = 128 * 1024
MAX_TEMPLATE_PREVIEW_BYTES = 512 * 1024
MAX_VISUALIZER_THUMBNAIL_BYTES = 256 * 1024
PLUGIN_LINK_RE = re.compile(r"ks://plugin/([^/'\"\s]+)/([^/'\"\s?]+)")


def _iter_strings(node: Any):
    if isinstance(node, str):
        yield node
    elif isinstance(node, dict):
        for val in node.values():
            yield from _iter_strings(val)
    elif isinstance(node, list):
        for item in node:
            yield from _iter_strings(item)


def _validate_card_template(
    assets_dir: Path,
    tpl_ref: str,
    label: str,
    plugin_id: str | None = None,
    declared_commands: set[str] | None = None,
) -> None:
    tpl_path = assets_dir / tpl_ref
    if not tpl_path.is_file():
        raise ValueError(f"Missing {label}: assets/{tpl_ref}")
    raw = tpl_path.read_bytes()
    parsed = json.loads(raw.decode("utf-8"))
    if len(raw) > MAX_CARD_TEMPLATE_BYTES:
        raise ValueError(
            f"Card template assets/{tpl_ref} is {len(raw)} bytes, exceeding Kiosk Satellite's "
            f"{MAX_CARD_TEMPLATE_BYTES}-byte (64 KB) limit"
        )
    if plugin_id is not None and declared_commands is not None:
        for text in _iter_strings(parsed):
            for match in PLUGIN_LINK_RE.finditer(text):
                link_plugin_id, link_command = match.group(1), match.group(2)
                if link_plugin_id == plugin_id and link_command not in declared_commands:
                    raise ValueError(
                        f"Card template assets/{tpl_ref} references undeclared plugin command "
                        f"'{link_command}' in '{match.group(0)}'"
                    )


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

    plugin_id = manifest["id"]
    declared_commands = {cmd["id"] for cmd in manifest.get("commands", [])}

    dashboard = manifest.get("dashboard", {})
    for skin in dashboard.get("skins", []):
        for ref in [skin.get("skin"), *skin.get("fonts", [])]:
            if ref and not (assets_dir / ref).is_file():
                raise ValueError(f"Missing skin asset: assets/{ref}")
        skin_ref = skin.get("skin")
        if skin_ref:
            skin_data = json.loads((assets_dir / skin_ref).read_text(encoding="utf-8"))
            for card_role, card_tpl in skin_data.get("cards", {}).items():
                if not isinstance(card_tpl, str):
                    raise ValueError(
                        f"Missing skin card template '{card_role}' in {skin_ref}: assets/{card_tpl}"
                    )
                _validate_card_template(
                    assets_dir,
                    card_tpl,
                    f"skin card template '{card_role}' in {skin_ref}",
                    plugin_id=plugin_id,
                    declared_commands=declared_commands,
                )

    for card in dashboard.get("cards", []):
        tpl = card.get("template")
        if tpl:
            _validate_card_template(
                assets_dir,
                tpl,
                "card template",
                plugin_id=plugin_id,
                declared_commands=declared_commands,
            )
        popup = card.get("popup")
        if isinstance(popup, dict) and popup.get("template"):
            _validate_card_template(
                assets_dir,
                popup["template"],
                "card popup template",
                plugin_id=plugin_id,
                declared_commands=declared_commands,
            )

    for tpl in dashboard.get("templates", []):
        tpl_ref = tpl.get("template")
        if tpl_ref:
            tpl_path = assets_dir / tpl_ref
            if not tpl_path.is_file():
                raise ValueError(f"Missing dashboard template: assets/{tpl_ref}")
            raw = tpl_path.read_bytes()
            parsed = json.loads(raw.decode("utf-8"))
            if not isinstance(parsed, dict):
                raise ValueError(f"Dashboard template assets/{tpl_ref} must be a JSON object")
            if len(raw) > MAX_DASHBOARD_TEMPLATE_BYTES:
                raise ValueError(
                    f"Dashboard template assets/{tpl_ref} is {len(raw)} bytes, exceeding "
                    f"{MAX_DASHBOARD_TEMPLATE_BYTES}-byte (128 KB) limit"
                )
        preview_ref = tpl.get("preview")
        if preview_ref:
            preview_path = assets_dir / preview_ref
            if not preview_path.is_file():
                raise ValueError(f"Missing dashboard template preview: assets/{preview_ref}")
            if preview_path.stat().st_size > MAX_TEMPLATE_PREVIEW_BYTES:
                raise ValueError(
                    f"Dashboard template preview assets/{preview_ref} exceeds "
                    f"{MAX_TEMPLATE_PREVIEW_BYTES}-byte (512 KB) limit"
                )

    vis_dir = assets_dir / "visualizers"
    if vis_dir.is_dir():
        for thumb in sorted(vis_dir.glob("*")):
            if thumb.is_file() and thumb.stat().st_size > MAX_VISUALIZER_THUMBNAIL_BYTES:
                raise ValueError(
                    f"Visualizer thumbnail {thumb.relative_to(plugin_root)} exceeds "
                    f"{MAX_VISUALIZER_THUMBNAIL_BYTES}-byte (256 KB) limit"
                )

    validate_i18n(assets_dir)


if __name__ == "__main__":
    root = Path(__file__).resolve().parents[1]
    validate_plugin(root)
    print("Plugin validation passed.")
