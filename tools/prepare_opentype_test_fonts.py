#!/usr/bin/env python3
# Copyright (c) 2026 huarangmeng. SPDX-License-Identifier: MIT
"""Prepare pinned, unmodified fonts for tests only; never called by test runtime.

Run from the repository root with Python -I. Local --ncm/--stix inputs avoid
font downloads; licenses are still fetched from their official sources.
"""

import argparse
import hashlib
from pathlib import Path
import shutil
import tarfile
import tempfile
import urllib.request

NCM_ARCHIVE = "https://download.gnu.org.ua/release/newcm/newcm-8.1.1.txz"
NCM_ARCHIVE_SHA = "1c10a9e2be6b0978a5d6e851094de72727237c1794ac200bc63604eb49adcba0"
NCM_MEMBER = "newcm-8.1.1/otf/NewCMMath-Regular.otf"
STIX_ROOT = "https://raw.githubusercontent.com/stipub/stixfonts/744a22a4dd626cd14d75728aef34fc8ad7c85db0"
# Compose's macOS reader validates this prefix before trying the Native test bundle.
RESOURCE_PATH = "composeResources/com.hrm.latex.fonts.opentype.tests/files/opentype-test-fonts"
FONTS = {
    "NewCMMath-Regular.otf": "d66ac1cc91c55c24d3636ae2df1238076debdff51841f9893fc5419cc2df3df7",
    "STIXTwoMath-Regular.otf": "3a5f3f26f40d5698b3c62dd085d48d6663696a3f80825aab8b553d5097518e8c",
}
LICENSES = (
    ("NCM-GUST-FONT-LICENSE.txt", "https://tug.org/fonts/licenses/GUST-FONT-LICENSE.txt",
     "49ea6cb9257bbee0a3979c48a774cd221550ac1c20c95549efe45fc99cc18050"),
    ("NCM-LPPL-1.3c.txt", "https://www.latex-project.org/lppl/lppl-1-3c.txt",
     "c1ae6e179a6d28bbd5c483fbacc744acc75e922d598281dc3390aab26126e163"),
    ("STIX-OFL.txt", STIX_ROOT + "/OFL.txt",
     "0c8825913b60d858aacdb33c4ca6660a7d64b0d6464702efbb19313f5765861a"),
)


def verified(data, expected, label):
    actual = hashlib.sha256(data).hexdigest()
    if actual != expected:
        raise ValueError(f"{label}: expected SHA256 {expected}, got {actual}; do not update pins automatically")
    return data


def download(url, expected):
    # Each untrusted download gets its own empty directory; nothing is executed.
    with tempfile.TemporaryDirectory(prefix="latex-test-font-download-") as directory:
        path = Path(directory) / "payload"
        with urllib.request.urlopen(url, timeout=90) as response, path.open("wb") as output:
            shutil.copyfileobj(response, output)
        return verified(path.read_bytes(), expected, url)


def prepare(output, ncm=None, stix=None):
    output = output / RESOURCE_PATH
    payloads = {}
    if ncm:
        payloads["NewCMMath-Regular.otf"] = Path(ncm).read_bytes()
    else:
        with tempfile.TemporaryDirectory(prefix="latex-test-font-archive-") as directory:
            archive_path = Path(directory) / "newcm.txz"
            archive_path.write_bytes(download(NCM_ARCHIVE, NCM_ARCHIVE_SHA))
            with tarfile.open(archive_path, "r:xz") as archive:
                member = archive.getmember(NCM_MEMBER)
                if not member.isfile() or member.size > 32 * 1024 * 1024:
                    raise ValueError("Expected one regular, bounded NCM font member")
                # Read only the known member; never extract paths or executable files.
                payloads["NewCMMath-Regular.otf"] = archive.extractfile(member).read()
    payloads["STIXTwoMath-Regular.otf"] = (Path(stix).read_bytes() if stix else download(
        STIX_ROOT + "/fonts/static_otf/STIXTwoMath-Regular.otf", FONTS["STIXTwoMath-Regular.otf"]))
    for name, digest in FONTS.items():
        verified(payloads[name], digest, name)
    for name, url, digest in LICENSES:
        payloads[name] = download(url, digest)
    # Preserve provenance and original embedded copyright; no renaming/subsetting.
    payloads["FONT-SOURCES.txt"] = (
        "Unmodified test-only fonts; excluded from production source sets.\n"
        f"New Computer Modern Math: {NCM_ARCHIVE} :: {NCM_MEMBER}\n"
        "Copyright (C) 2019-2026 Antonis Tsolomitis; GUST Font License / LPPL 1.3c+.\n"
        f"STIX Two Math v2.13 b171: {STIX_ROOT}/fonts/static_otf/STIXTwoMath-Regular.otf\n"
        "Copyright 2001-2021 The STIX Fonts Project Authors; SIL OFL 1.1.\n"
        + "".join(f"{digest}  {name}\n" for name, digest in FONTS.items())
    ).encode()
    output.mkdir(parents=True, exist_ok=True)
    for name, data in payloads.items():
        (output / name).write_bytes(data)
    print(f"Prepared {len(FONTS)} verified fonts with licenses in {output}")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--output", type=Path, required=True)
    parser.add_argument("--ncm", type=Path)
    parser.add_argument("--stix", type=Path)
    args = parser.parse_args()
    prepare(args.output, args.ncm, args.stix)
