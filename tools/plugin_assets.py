"""Collect and validate Kiosk Satellite plugin assets."""
from __future__ import annotations

from pathlib import Path

MAX_PACKAGE_BYTES = 4 * 1024 * 1024  # 4 MB Kiosk Satellite plugin package limit


def asset_files(plugin_root: Path) -> list[tuple[str, Path]]:
    """Return sorted `(archive_relative_path, disk_path)` pairs for `assets/`."""
    assets_dir = plugin_root / "assets"
    if not assets_dir.is_dir():
        return []

    files: list[tuple[str, Path]] = []
    total_bytes = 0
    for file_path in sorted(assets_dir.rglob("*")):
        if not file_path.is_file():
            continue
        rel = file_path.relative_to(plugin_root).as_posix()
        total_bytes += file_path.stat().st_size
        files.append((rel, file_path))

    if total_bytes > MAX_PACKAGE_BYTES:
        raise ValueError(
            f"Assets exceed maximum package size ({total_bytes} > {MAX_PACKAGE_BYTES} bytes)"
        )
    return files
