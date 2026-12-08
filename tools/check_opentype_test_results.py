#!/usr/bin/env python3
# Copyright (c) 2026 huarangmeng. SPDX-License-Identifier: MIT
"""Fail CI if the real-font suite was absent, skipped or failed."""
import argparse
from pathlib import Path
import xml.etree.ElementTree as ET


def check(directory, test_class="RealOpenTypePlatformTest", minimum=5):
    cases = []
    for report in Path(directory).rglob("*.xml"):
        root = ET.parse(report).getroot()
        cases.extend(case for case in root.iter("testcase")
                     if test_class in case.get("classname", "") or
                     test_class in root.get("name", ""))
    if len(cases) < minimum:
        raise ValueError(f"{directory}: {test_class}: expected >= {minimum} executed tests, found {len(cases)}")
    for case in cases:
        if any(case.find(tag) is not None for tag in ("skipped", "failure", "error")):
            raise ValueError(f"{directory}: {test_class}.{case.get('name')}: failed or skipped")
    print(f"{directory}: {test_class}: {len(cases)} real-font tests executed successfully")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("directory", type=Path)
    parser.add_argument("--class-name", default="RealOpenTypePlatformTest")
    parser.add_argument("--minimum", type=int, default=5)
    args = parser.parse_args()
    check(args.directory, args.class_name, args.minimum)
