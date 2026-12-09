"""Unit tests for Android SDK platform resolution."""
from __future__ import annotations

import sys
import tempfile
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / "tools"))

from android_sdk import android_platform


class AndroidSdkTest(unittest.TestCase):
    def test_selects_requested_or_latest_platform(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            sdk = Path(tmp)
            for ver in ("34", "35"):
                jar = sdk / "platforms" / f"android-{ver}" / "android.jar"
                jar.parent.mkdir(parents=True)
                jar.write_bytes(b"")
            self.assertEqual(android_platform(sdk).parent.name, "android-35")
            self.assertEqual(android_platform(sdk, "34").parent.name, "android-34")

    def test_raises_when_missing(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            with self.assertRaises(ValueError):
                android_platform(Path(tmp))


if __name__ == "__main__":
    unittest.main()
