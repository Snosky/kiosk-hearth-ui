"""Validate and serialize `kiosk-satellite-plugin.json`."""
from __future__ import annotations

import json
import re
from pathlib import Path
from typing import Any

ID_RE = re.compile(r"^[a-z0-9][a-z0-9-]*$")
SEMVER_RE = re.compile(r"^\d+\.\d+\.\d+(?:-[0-9A-Za-z.-]+)?$")

ALLOWED_CAPABILITIES = {
    "dashboard.skin",
    "dashboard.card",
    "overlay",
    "entities",
    "host.read",
    "ha",
    "voice.skin",
    "voice.text",
}

ALLOWED_CARD_SETTING_TYPES = {"entity", "text", "switch", "select", "number", "icon"}
DISPLAY_NAME_PREFIX = "Hearth UI - "


def validate_manifest_data(data: dict[str, Any]) -> None:
    """Validate plugin manifest structure and card setting types."""
    if data.get("schemaVersion") != 1:
        raise ValueError("schemaVersion must be 1")
    if data.get("apiVersion") != 1:
        raise ValueError("apiVersion must be 1")

    plugin_id = data.get("id")
    if not isinstance(plugin_id, str) or not ID_RE.match(plugin_id):
        raise ValueError("id must be a non-empty lowercase kebab-case string")

    for required in ("name", "version", "license"):
        val = data.get(required)
        if not isinstance(val, str) or not val.strip():
            raise ValueError(f"{required} must be a non-empty string")

    if not SEMVER_RE.match(data["version"]):
        raise ValueError(f"version '{data['version']}' must follow semantic versioning")

    capabilities = data.get("capabilities", [])
    if not isinstance(capabilities, list) or not capabilities:
        raise ValueError("capabilities must be a non-empty list")
    unknown_caps = set(capabilities) - ALLOWED_CAPABILITIES
    if unknown_caps:
        raise ValueError(f"Unsupported capabilities: {sorted(unknown_caps)}")

    dashboard = data.get("dashboard", {})
    if not isinstance(dashboard, dict):
        raise ValueError("dashboard must be an object")

    _validate_skins(dashboard.get("skins", []))
    _validate_cards(dashboard.get("cards", []))


def _validate_skins(skins: Any) -> None:
    if not isinstance(skins, list):
        raise ValueError("dashboard.skins must be a list")

    seen_keys: set[str] = set()
    for skin in skins:
        if not isinstance(skin, dict):
            raise ValueError("Each skin entry must be an object")
        key = skin.get("key")
        if not isinstance(key, str) or not key.strip():
            raise ValueError("Each skin must define a non-empty 'key'")
        if key in seen_keys:
            raise ValueError(f"Duplicate skin key: {key}")
        seen_keys.add(key)

        name = skin.get("name")
        if not isinstance(name, str) or not name.startswith(DISPLAY_NAME_PREFIX):
            raise ValueError(f"Skin '{key}' name must start with '{DISPLAY_NAME_PREFIX}'")
        if not isinstance(skin.get("skin"), str) or not skin["skin"].strip():
            raise ValueError(f"Skin '{key}' must define a non-empty 'skin' path")


def _validate_cards(cards: Any) -> None:
    if not isinstance(cards, list):
        raise ValueError("dashboard.cards must be a list")

    seen_keys: set[str] = set()
    for card in cards:
        if not isinstance(card, dict):
            raise ValueError("Each card entry must be an object")
        key = card.get("key")
        if not isinstance(key, str) or not key.strip():
            raise ValueError("Each card must define a non-empty 'key'")
        if key in seen_keys:
            raise ValueError(f"Duplicate card key: {key}")
        seen_keys.add(key)

        for field in ("name", "template"):
            if not isinstance(card.get(field), str) or not card[field].strip():
                raise ValueError(f"Card '{key}' must define a non-empty '{field}'")
        if not card["name"].startswith(DISPLAY_NAME_PREFIX):
            raise ValueError(f"Card '{key}' name must start with '{DISPLAY_NAME_PREFIX}'")

        settings = card.get("settings", [])
        if not isinstance(settings, list):
            raise ValueError(f"Card '{key}' settings must be a list")
        seen_settings: set[str] = set()
        for setting in settings:
            s_key = setting.get("key")
            s_type = setting.get("type")
            if not isinstance(s_key, str) or not s_key.strip():
                raise ValueError(f"Card '{key}' has a setting without a valid 'key'")
            if s_key in seen_settings:
                raise ValueError(f"Card '{key}' has duplicate setting key '{s_key}'")
            seen_settings.add(s_key)
            if s_type not in ALLOWED_CARD_SETTING_TYPES:
                raise ValueError(
                    f"Card '{key}' setting '{s_key}' has unsupported type '{s_type}'"
                )


def build_manifest(manifest_path: Path, version_override: str | None = None) -> bytes:
    """Load, validate, optionally override version, and return serialized manifest bytes."""
    if not manifest_path.is_file():
        raise ValueError(f"Manifest file not found: {manifest_path}")

    data = json.loads(manifest_path.read_text(encoding="utf-8"))
    if version_override:
        data["version"] = version_override
    validate_manifest_data(data)
    return (json.dumps(data, ensure_ascii=False, indent=2) + "\n").encode("utf-8")
