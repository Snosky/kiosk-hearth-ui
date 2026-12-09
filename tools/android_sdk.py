"""Locate installed Android SDK platforms and build-tools."""
from __future__ import annotations

from pathlib import Path


def _version_key(name: str) -> tuple[int, ...]:
    parts: list[int] = []
    for token in name.removeprefix("android-").split("."):
        if token.isdigit():
            parts.append(int(token))
    return tuple(parts)


def android_platform(sdk_root: Path, requested: str | None = None) -> Path:
    """Return path to `android.jar` for the requested or latest installed platform."""
    platforms_dir = sdk_root / "platforms"
    if not platforms_dir.is_dir():
        raise ValueError(f"Android SDK platforms directory not found: {platforms_dir}")

    if requested:
        candidate = platforms_dir / f"android-{requested}" / "android.jar"
        if candidate.is_file():
            return candidate
        raise ValueError(f"Requested Android platform not found: {candidate}")

    candidates = sorted(
        (p for p in platforms_dir.glob("android-*/android.jar") if p.is_file()),
        key=lambda p: _version_key(p.parent.name),
    )
    if not candidates:
        raise ValueError(f"No Android platforms installed under {platforms_dir}")
    return candidates[-1]
