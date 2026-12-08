#!/usr/bin/env python3
# Copyright (c) 2026 huarangmeng. SPDX-License-Identifier: MIT
"""Prove full real fonts/licenses occur only in the instrumentation APK, not the app."""
import argparse
from pathlib import Path
import zipfile

ASSET_PATH = "assets/composeResources/com.hrm.latex.fonts.opentype.tests/files/opentype-test-fonts/"
FONT_NAMES = {"NewCMMath-Regular.otf", "STIXTwoMath-Regular.otf"}
LICENSE_NAMES = {"NCM-GUST-FONT-LICENSE.txt", "NCM-LPPL-1.3c.txt", "STIX-OFL.txt", "FONT-SOURCES.txt"}


def check(root):
    test_count = app_count = 0
    for apk in Path(root).rglob("*.apk"):
        with zipfile.ZipFile(apk) as archive:
            names = archive.namelist()
            fonts = {Path(name).name for name in names} & FONT_NAMES
            if "androidTest" in apk.parts:
                test_count += 1
                if not {ASSET_PATH + name for name in FONT_NAMES} <= set(names):
                    raise ValueError(f"{apk}: both real test fonts are required at {ASSET_PATH}")
                if not {ASSET_PATH + name for name in LICENSE_NAMES} <= set(names):
                    raise ValueError(f"{apk}: test fonts are missing licenses at {ASSET_PATH}")
            else:
                app_count += 1
                if fonts or any("opentype-test-fonts" in name for name in names):
                    raise ValueError(f"{apk}: test-only resources leaked into app")
    if not app_count or not test_count:
        raise ValueError("Expected both the normal app APK and instrumentation APK")
    print(f"Verified {app_count} app and {test_count} test APKs: real fonts are test-only")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("directory", type=Path)
    check(parser.parse_args().directory)
