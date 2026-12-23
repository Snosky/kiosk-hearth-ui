#!/usr/bin/env python3
"""Build a Kiosk Satellite plugin ZIP package and SHA-256 checksum."""
from __future__ import annotations

import argparse
import hashlib
import json
import os
import shutil
import subprocess
import sys
import tempfile
import zipfile
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from android_sdk import android_platform
from plugin_assets import MAX_PACKAGE_BYTES, asset_files
from plugin_manifest import build_manifest

ROOT = Path(__file__).resolve().parents[1]


def java_tool(name: str) -> str:
    java_root = os.environ.get("JAVA_HOME")
    if java_root:
        candidate = Path(java_root) / "bin" / name
        if candidate.is_file():
            return str(candidate)
    return shutil.which(name) or name


def _add_zip_entry(archive: zipfile.ZipFile, name: str, data: bytes) -> None:
    info = zipfile.ZipInfo(name, date_time=(2020, 1, 1, 0, 0, 0))
    info.compress_type = zipfile.ZIP_DEFLATED
    info.external_attr = 0o644 << 16
    archive.writestr(info, data)


def build_plugin(plugin: Path, version_override: str | None, requested_platform: str | None) -> Path:
    manifest_bytes = build_manifest(plugin / "kiosk-satellite-plugin.json", version_override)
    manifest = json.loads(manifest_bytes)
    assets = asset_files(plugin)

    out = plugin / "dist"
    out.mkdir(exist_ok=True)
    code = "entryClass" in manifest

    jar_bytes = b""
    if code:
        sdk_root = Path(
            os.environ.get(
                "ANDROID_HOME",
                os.environ.get("ANDROID_SDK_ROOT", str(Path.home() / "android-sdk")),
            )
        )
        build_tools = sorted(
            [
                *(sdk_root / "build-tools").glob("*/d8"),
                *(sdk_root / "build-tools").glob("*/d8.bat"),
            ],
            key=lambda p: tuple(int(v) for v in p.parent.name.split(".") if v.isdigit()),
        )
        if not build_tools:
            raise SystemExit("Set ANDROID_HOME to an Android SDK with build-tools installed.")
        platform = android_platform(sdk_root, requested_platform)

        with tempfile.TemporaryDirectory(prefix="hearth-ui-build-") as temp_dir:
            temp = Path(temp_dir)
            sdk_classes, classes, dex = (temp / "sdk", temp / "classes", temp / "dex")
            for folder in (sdk_classes, classes, dex):
                folder.mkdir()

            subprocess.run(
                [
                    java_tool("javac"),
                    "--release",
                    "8",
                    "-cp",
                    str(platform),
                    "-d",
                    str(sdk_classes),
                    *map(str, sorted((plugin / "sdk/src").rglob("*.java"))),
                ],
                check=True,
            )
            sdk_jar = out / "kiosk-plugin-sdk-1.jar"
            subprocess.run([java_tool("jar"), "cf", str(sdk_jar), "-C", str(sdk_classes), "."], check=True)
            subprocess.run(
                [
                    java_tool("javac"),
                    "--release",
                    "8",
                    "-cp",
                    os.pathsep.join([str(sdk_jar), str(platform)]),
                    "-d",
                    str(classes),
                    *map(str, sorted((plugin / "src").rglob("*.java"))),
                ],
                check=True,
            )
            subprocess.run(
                [
                    str(build_tools[-1]),
                    "--min-api",
                    str(manifest["minAndroidSdk"]),
                    "--lib",
                    str(platform),
                    "--classpath",
                    str(sdk_jar),
                    "--output",
                    str(dex),
                    *map(str, sorted(classes.rglob("*.class"))),
                ],
                check=True,
            )
            jar_path = temp / "plugin.jar"
            with zipfile.ZipFile(jar_path, "w", zipfile.ZIP_DEFLATED) as archive:
                for dex_file in sorted(dex.glob("*.dex")):
                    _add_zip_entry(archive, dex_file.name, dex_file.read_bytes())
            jar_bytes = jar_path.read_bytes()

    package = out / f"{manifest['id']}-{manifest['version']}.zip"
    license_bytes = (plugin / "LICENSE").read_bytes()
    packaged_assets: list[tuple[str, bytes]] = []
    for name, file in assets:
        raw = file.read_bytes()
        if name.startswith("assets/cards/") and name.endswith(".json"):
            raw = json.dumps(json.loads(raw.decode("utf-8")), ensure_ascii=False, separators=(",", ":")).encode("utf-8")
        packaged_assets.append((name, raw))

    expanded = (
        len(manifest_bytes)
        + len(jar_bytes)
        + len(license_bytes)
        + sum(len(raw) for _, raw in packaged_assets)
    )
    if expanded > MAX_PACKAGE_BYTES:
        raise SystemExit("Expanded plugin exceeds 4 MB")

    with zipfile.ZipFile(package, "w", zipfile.ZIP_DEFLATED) as archive:
        _add_zip_entry(archive, "kiosk-satellite-plugin.json", manifest_bytes)
        if code:
            _add_zip_entry(archive, "plugin.jar", jar_bytes)
        _add_zip_entry(archive, "LICENSE", license_bytes)
        for name, raw in packaged_assets:
            _add_zip_entry(archive, name, raw)

    if package.stat().st_size > MAX_PACKAGE_BYTES:
        package.unlink()
        raise SystemExit("Plugin ZIP must be at most 4 MB")

    digest = hashlib.sha256(package.read_bytes()).hexdigest()
    package.with_suffix(".zip.sha256").write_text(f"{digest}  {package.name}\n", encoding="utf-8")
    (out / "kiosk-satellite-plugin.json").write_bytes(manifest_bytes)
    print(f"Package: {package}\nSHA-256: {digest}")
    return package


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("plugin", nargs="?", default=str(ROOT), help="Path to the plugin repository")
    parser.add_argument("--version", help="Package version override, normally supplied by the release tag")
    parser.add_argument("--android-platform", help="Installed platform version, for example 35 or 37.0")
    parsed = parser.parse_args()
    build_plugin(Path(parsed.plugin).resolve(), parsed.version, parsed.android_platform)
