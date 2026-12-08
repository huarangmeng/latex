#!/usr/bin/env python3
# Copyright (c) 2026 huarangmeng. SPDX-License-Identifier: MIT
"""Small offline checks for the download integrity and no-silent-skip CI gates."""
import hashlib
from pathlib import Path
import runpy
import tempfile
import unittest
import zipfile

HERE = Path(__file__).resolve().parent
prepare = runpy.run_path(str(HERE / "prepare_opentype_test_fonts.py"))
results = runpy.run_path(str(HERE / "check_opentype_test_results.py"))
apks = runpy.run_path(str(HERE / "check_opentype_test_apks.py"))


class OpenTypeTestToolsTest(unittest.TestCase):
    def test_hash_gate_rejects_any_changed_font(self):
        expected = hashlib.sha256(b"authorized fixture").hexdigest()
        self.assertEqual(b"authorized fixture", prepare["verified"](b"authorized fixture", expected, "font"))
        with self.assertRaises(ValueError):
            prepare["verified"](b"changed fixture", expected, "font")

    def test_report_gate_requires_real_execution_and_rejects_skips(self):
        with tempfile.TemporaryDirectory() as directory:
            with self.assertRaises(ValueError):
                results["check"](directory)
            path = Path(directory) / "TEST-real.xml"
            cases = ''.join(f'<testcase classname="RealOpenTypePlatformTest" name="test{i}"/>' for i in range(5))
            path.write_text(f'<testsuite>{cases}</testsuite>')
            results["check"](directory)
            path.write_text(f'<testsuite>{cases}<testcase classname="RealOpenTypePlatformTest"><skipped/></testcase></testsuite>')
            with self.assertRaises(ValueError):
                results["check"](directory)

    def test_apk_gate_rejects_production_font_leak(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            app = root / 'debug' / 'app.apk'
            test = root / 'androidTest' / 'debug' / 'test.apk'
            app.parent.mkdir(parents=True)
            test.parent.mkdir(parents=True)
            with zipfile.ZipFile(app, 'w') as archive:
                archive.writestr('AndroidManifest.xml', b'fixture')
            with zipfile.ZipFile(test, 'w') as archive:
                for name in apks['FONT_NAMES'] | apks['LICENSE_NAMES']:
                    archive.writestr('assets/opentype-test-fonts/' + name, b'fixture')
            apks['check'](root)
            with zipfile.ZipFile(app, 'a') as archive:
                archive.writestr('assets/NewCMMath-Regular.otf', b'fixture')
            with self.assertRaises(ValueError):
                apks['check'](root)


if __name__ == '__main__':
    unittest.main()
