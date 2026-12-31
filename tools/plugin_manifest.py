"""Validate and serialize `kiosk-satellite-plugin.json`."""
from __future__ import annotations

import json
import re
from pathlib import Path
from typing import Any

ID_RE = re.compile(r"^[a-z0-9][a-z0-9-]*$")
COMMAND_ID_RE = re.compile(r"^[a-z][a-zA-Z0-9]{0,39}$")
MAX_COMMANDS = 20
SEMVER_RE = re.compile(r"^\d+\.\d+\.\d+(?:-[0-9A-Za-z.-]+)?$")

ALLOWED_CAPABILITIES = {
    "dashboard.skin",
    "dashboard.card",
    "dashboard.template",
    "overlay",
    "view",
    "native",
    "entities",
    "host.read",
    "host.control",
    "ha",
    "shizuku",
    "screensaver",
    "screensaver.mode",
    "noise",
    "voice.skin",
    "voice.text",
    "voice.speak",
    "vision.match",
    "voice.match",
    "camera",
    "barcode",
    "microphone",
    "ma",
    "player",
    "visualizer",
    "playback.audio",
    "device.owner",
}

APP_VERSION_RE = re.compile(r"^[0-9]{4}\.(?:[1-9]|1[0-2])\.(?:0|[1-9][0-9]{0,3})$")
CAPABILITY_APP_VERSIONS = {
    "dashboard.skin": "2026.12.3",
    "dashboard.card": "2026.12.3",
    "dashboard.template": "2026.12.3",
    "vision.match": "2026.12.20",
    "voice.match": "2026.12.20",
    "microphone": "2026.12.28",
    "view": "2026.12.29",
    "voice.speak": "2026.12.41",
    "visualizer": "2026.12.45",
    "playback.audio": "2026.12.45",
}

ALLOWED_CARD_GROUPS = {
    "controls",
    "information",
    "layout",
}
ALLOWED_CARD_SETTING_TYPES = {
    "entity",
    "entities",
    "text",
    "template",
    "switch",
    "select",
    "number",
    "icon",
    "color",
    "list",
}
ALLOWED_LIST_FIELD_TYPES = {
    "string",
    "boolean",
    "number",
    "select",
    "color",
    "entity",
    "icon",
    "dashboard",
    "cameraView",
}
MAX_CARDS = 16
MAX_TEMPLATES = 8
MAX_CARD_SETTINGS = 24
MAX_CARD_DESCRIPTION_CHARS = 120
MAX_LIST_ITEMS = 32
MAX_MANIFEST_BYTES = 32 * 1024
DISPLAY_NAME_PREFIX = "Hearth UI - "


def _parse_app_version(version: str) -> tuple[int, int, int]:
    parts = version.split(".")
    return (int(parts[0]), int(parts[1]), int(parts[2]))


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

    min_app_version = data.get("minAppVersion")
    if min_app_version is not None:
        if not isinstance(min_app_version, str) or not APP_VERSION_RE.match(min_app_version):
            raise ValueError(f"minAppVersion '{min_app_version}' must match YYYY.M.N")
        parsed_min = _parse_app_version(min_app_version)
        for cap in capabilities:
            required_ver = CAPABILITY_APP_VERSIONS.get(cap)
            if required_ver and parsed_min < _parse_app_version(required_ver):
                raise ValueError(
                    f"Capability '{cap}' requires minAppVersion >= '{required_ver}' "
                    f"(got '{min_app_version}')"
                )

    if "commands" in data:
        _validate_commands(data["commands"])

    dashboard = data.get("dashboard", {})
    if not isinstance(dashboard, dict):
        raise ValueError("dashboard must be an object")

    skin_keys = _validate_skins(dashboard.get("skins", []))
    _validate_cards(dashboard.get("cards", []))
    templates = dashboard.get("templates", [])
    _validate_templates(templates, skin_keys)
    if "dashboard.template" in capabilities and not templates:
        raise ValueError("Capability 'dashboard.template' requires at least one entry in dashboard.templates")
    if templates and "dashboard.template" not in capabilities:
        raise ValueError("dashboard.templates requires 'dashboard.template' capability")


def _validate_commands(commands: Any) -> None:
    if not isinstance(commands, list):
        raise ValueError("commands must be a list")
    if len(commands) > MAX_COMMANDS:
        raise ValueError(f"commands must contain at most {MAX_COMMANDS} entries")

    seen_ids: set[str] = set()
    for cmd in commands:
        if not isinstance(cmd, dict):
            raise ValueError("Each command entry must be an object")
        cmd_id = cmd.get("id")
        if not isinstance(cmd_id, str) or not COMMAND_ID_RE.match(cmd_id):
            raise ValueError(
                f"Command id '{cmd_id}' must start with a lowercase letter and contain only "
                "letters or digits (max 40 chars)"
            )
        if cmd_id in seen_ids:
            raise ValueError(f"Duplicate command id: {cmd_id}")
        seen_ids.add(cmd_id)

        title = cmd.get("title")
        if not isinstance(title, str) or not title.strip():
            raise ValueError(f"Command '{cmd_id}' must define a non-empty 'title'")


def _validate_skins(skins: Any) -> set[str]:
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
    return seen_keys


def _validate_templates(templates: Any, skin_keys: set[str]) -> None:
    if not isinstance(templates, list):
        raise ValueError("dashboard.templates must be a list")
    if len(templates) > MAX_TEMPLATES:
        raise ValueError(f"dashboard.templates must contain at most {MAX_TEMPLATES} entries")

    seen_keys: set[str] = set()
    for tpl in templates:
        if not isinstance(tpl, dict):
            raise ValueError("Each template entry must be an object")
        key = tpl.get("key")
        if not isinstance(key, str) or not key.strip():
            raise ValueError("Each template must define a non-empty 'key'")
        if key in seen_keys:
            raise ValueError(f"Duplicate template key: {key}")
        seen_keys.add(key)

        name = tpl.get("name")
        if not isinstance(name, str) or not name.startswith(DISPLAY_NAME_PREFIX):
            raise ValueError(f"Template '{key}' name must start with '{DISPLAY_NAME_PREFIX}'")
        if len(name) > 40:
            raise ValueError(f"Template '{key}' name must be at most 40 characters")
        if not isinstance(tpl.get("template"), str) or not tpl["template"].strip():
            raise ValueError(f"Template '{key}' must define a non-empty 'template' path")
        description = tpl.get("description")
        if description is not None and (not isinstance(description, str) or len(description) > MAX_CARD_DESCRIPTION_CHARS):
            raise ValueError(
                f"Template '{key}' description must be a string of at most {MAX_CARD_DESCRIPTION_CHARS} characters"
            )
        skin_ref = tpl.get("skin")
        if skin_ref is not None and skin_ref not in skin_keys:
            raise ValueError(f"Template '{key}' references unknown skin '{skin_ref}'")


def _validate_cards(cards: Any) -> None:
    if not isinstance(cards, list):
        raise ValueError("dashboard.cards must be a list")
    if len(cards) > MAX_CARDS:
        raise ValueError(f"dashboard.cards must contain at most {MAX_CARDS} entries")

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

        group = card.get("group")
        if group is not None and group not in ALLOWED_CARD_GROUPS:
            raise ValueError(
                f"Card '{key}' has invalid group '{group}'. Allowed groups: {sorted(ALLOWED_CARD_GROUPS)}"
            )

        description = card.get("description")
        if description is not None:
            if not isinstance(description, str) or len(description) > MAX_CARD_DESCRIPTION_CHARS:
                raise ValueError(
                    f"Card '{key}' description must be a string of at most "
                    f"{MAX_CARD_DESCRIPTION_CHARS} characters"
                )

        popup = card.get("popup")
        if popup is not None:
            if not isinstance(popup, dict) or not isinstance(popup.get("template"), str) or not popup["template"].strip():
                raise ValueError(f"Card '{key}' popup must define a non-empty 'template'")

        settings = card.get("settings", [])
        if not isinstance(settings, list):
            raise ValueError(f"Card '{key}' settings must be a list")
        if len(settings) > MAX_CARD_SETTINGS:
            raise ValueError(
                f"Card '{key}' defines {len(settings)} settings, exceeding Kiosk Satellite's "
                f"limit of {MAX_CARD_SETTINGS}"
            )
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
            if s_type == "list":
                _validate_list_setting(key, s_key, setting)
            elif s_type == "select":
                for opt in setting.get("options", []):
                    if not isinstance(opt, dict) or not isinstance(opt.get("value"), str):
                        raise ValueError(
                            f"Card '{key}' select setting '{s_key}' option values must be strings"
                        )


def _validate_list_setting(card_key: str, setting_key: str, setting: dict[str, Any]) -> None:
    max_items = setting.get("maxItems")
    if max_items is not None:
        if isinstance(max_items, bool) or not isinstance(max_items, int) or max_items < 1 or max_items > MAX_LIST_ITEMS:
            raise ValueError(
                f"Card '{card_key}' list setting '{setting_key}' maxItems must be between 1 and {MAX_LIST_ITEMS}"
            )
    fields = setting.get("fields")
    if not isinstance(fields, list) or not fields:
        raise ValueError(f"Card '{card_key}' list setting '{setting_key}' must define a non-empty 'fields' list")
    seen_fields: set[str] = set()
    for field in fields:
        if not isinstance(field, dict):
            raise ValueError(f"Card '{card_key}' list setting '{setting_key}' fields must be objects")
        f_key = field.get("key")
        f_type = field.get("type")
        if not isinstance(f_key, str) or not f_key.strip():
            raise ValueError(f"Card '{card_key}' list setting '{setting_key}' has a field without a valid 'key'")
        if f_key in seen_fields:
            raise ValueError(f"Card '{card_key}' list setting '{setting_key}' has duplicate field key '{f_key}'")
        seen_fields.add(f_key)
        if f_type not in ALLOWED_LIST_FIELD_TYPES:
            raise ValueError(
                f"Card '{card_key}' list setting '{setting_key}' field '{f_key}' has unsupported type '{f_type}'"
            )
        if f_type == "select":
            opts = field.get("options")
            if not isinstance(opts, list) or not all(isinstance(o, str) and o.strip() for o in opts):
                raise ValueError(
                    f"Card '{card_key}' list setting '{setting_key}' select field '{f_key}' options must be non-empty strings"
                )
        domains = field.get("domains")
        if domains is not None:
            if not isinstance(domains, list) or not all(isinstance(d, str) and d.strip() for d in domains):
                raise ValueError(
                    f"Card '{card_key}' list setting '{setting_key}' field '{f_key}' domains must be a list of non-empty strings"
                )


def build_manifest(manifest_path: Path, version_override: str | None = None) -> bytes:
    """Load, validate, optionally override version, and return compact serialized manifest bytes."""
    if not manifest_path.is_file():
        raise ValueError(f"Manifest file not found: {manifest_path}")

    data = json.loads(manifest_path.read_text(encoding="utf-8"))
    if version_override:
        data["version"] = version_override
    validate_manifest_data(data)
    serialized = json.dumps(data, ensure_ascii=False, separators=(",", ":")).encode("utf-8")
    if len(serialized) > MAX_MANIFEST_BYTES:
        raise ValueError(
            f"Serialized manifest is {len(serialized)} bytes, exceeding Kiosk Satellite's "
            f"{MAX_MANIFEST_BYTES}-byte (32 KB) limit"
        )
    return serialized
