#!/usr/bin/env python3
"""Run Hearth UI validation, Python unit tests, and optional Java SDK tests."""
from __future__ import annotations

import argparse
import os
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from android_sdk import android_platform
from validate_plugin import validate_plugin

ROOT = Path(__file__).resolve().parents[1]


def java_tool(name: str) -> str:
    java_home = os.environ.get("JAVA_HOME")
    return str(Path(java_home) / "bin" / name) if java_home else name


def run_python_checks() -> None:
    if (ROOT / "kiosk-satellite-plugin.json").is_file():
        validate_plugin(ROOT)
    suite = unittest.defaultTestLoader.discover(
        start_dir=str(ROOT / "tests"),
        pattern="test_*.py",
        top_level_dir=str(ROOT),
    )
    result = unittest.TextTestRunner(verbosity=2).run(suite)
    if not result.wasSuccessful():
        raise SystemExit(1)


def run_java_tests(requested_platform: str | None) -> None:
    test_sources = sorted((ROOT / "tests").rglob("*.java"))
    if not test_sources:
        print("No Java tests present yet; skipping Java compilation.")
        return

    sdk_root = Path(
        os.environ.get(
            "ANDROID_HOME",
            os.environ.get("ANDROID_SDK_ROOT", str(Path.home() / "android-sdk")),
        )
    )
    if requested_platform is None and not (sdk_root / "platforms").is_dir():
        print("Android SDK not installed; skipping Java compilation and tests.")
        return
    platform = str(android_platform(sdk_root, requested_platform))
    sources = [
        *sorted((ROOT / "sdk/src").rglob("*.java")),
        *sorted((ROOT / "src").rglob("*.java")),
        *test_sources,
    ]
    test_classes = [
        "fr.snosky.hearthui.VoiceSkinControllerTest",
        "fr.snosky.hearthui.DeviceSettingsResolverTest",
    ]
    with tempfile.TemporaryDirectory(prefix="hearth-ui-test-") as directory:
        subprocess.run(
            [
                java_tool("javac"),
                "--release",
                "8",
                "-cp",
                platform,
                "-d",
                directory,
                *map(str, sources),
            ],
            check=True,
        )
        for test_class in test_classes:
            class_file = Path(directory) / (test_class.replace(".", "/") + ".class")
            if not class_file.is_file():
                continue
            subprocess.run(
                [
                    java_tool("java"),
                    "-ea",
                    "-cp",
                    os.pathsep.join([directory, platform]),
                    test_class,
                ],
                check=True,
                cwd=ROOT,
            )


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument(
        "--android-platform",
        help="Installed Android platform version, for example 35 or 37.0",
    )
    parsed = parser.parse_args()
    run_python_checks()
    run_java_tests(parsed.android_platform)
    print("All Hearth UI checks passed.")
