"""Positive and deliberately invalid hygiene fixtures, all inside build/."""
import hashlib
import json
import tempfile
import unittest
from pathlib import Path

from check_repository_hygiene import ROOT, check


class HygieneTest(unittest.TestCase):
    def setUp(self):
        (ROOT / "build").mkdir(exist_ok=True)
        tmp = tempfile.TemporaryDirectory(prefix="hygiene-test-", dir=ROOT / "build")
        self.addCleanup(tmp.cleanup)
        self.root = Path(tmp.name)
        self.write("VERSIONING.md", "## 当前状态：2.0.20 / versionCode 63")
        self.write("AGENTS.md", "版本查VERSIONING.md")
        self.write("GIT_WORKFLOW.md", "版本查VERSIONING.md")
        self.write("app/build.gradle.kts", 'versionName = "2.0.20"\nversionCode = 63')
        data = b"fixture only"
        digest = hashlib.sha256(data).hexdigest()
        self.write("README.md", f"**2.0.20 / versionCode 63** {digest} {len(data):,}")
        self.write("dist/manifest.json", json.dumps({"version": "2.0.20", "versionCode": 63,
                   "apk": "YanXu.apk", "sha256": digest, "bytes": len(data)}))
        (self.root / "dist/YanXu.apk").write_bytes(data)

    def write(self, name, content):
        path = self.root / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(content, encoding="utf-8")

    def test_positive(self):
        result = check(self.root, True)
        self.assertEqual([], result["errors"])
        self.assertEqual(6, result["filesRead"])

    def test_stale_readme(self):
        self.write("README.md", "**2.0.13 / versionCode 56**")
        self.assertTrue(check(self.root)["errors"])

    def test_duplicate_version(self):
        self.write("AGENTS.md", "VERSIONING.md 当前2.0.17 / versionCode 60")
        self.assertTrue(check(self.root)["errors"])

    def test_source_mismatch(self):
        self.write("app/build.gradle.kts", 'versionName = "2.0.19"\nversionCode = 62')
        self.assertTrue(check(self.root)["errors"])

    def test_explicit_unpublished_source_keeps_real_release(self):
        self.write("VERSIONING.md", "## 当前状态：2.0.21 / versionCode 64")
        self.write("app/build.gradle.kts", 'versionName = "2.0.21"\nversionCode = 64')
        readme = self.root / "README.md"
        readme.write_text(readme.read_text(encoding="utf-8") + "\n未发布源码：2.0.21 / versionCode 64", encoding="utf-8")
        self.assertEqual([], check(self.root, True)["errors"])

    def test_temporary_artifacts_even_if_ignored(self):
        self.write(".parpdf-a.txt", "log")
        self.write("build-second-repair.txt", "log")
        (self.root / "build-out").mkdir()
        self.assertEqual(3, len(check(self.root)["errors"]))

    def test_missing_document(self):
        (self.root / "AGENTS.md").unlink()
        self.assertEqual(1, check(self.root)["missing"])

    def test_apk_corruption(self):
        (self.root / "dist/YanXu.apk").write_bytes(b"changed")
        self.assertTrue(check(self.root, True)["errors"])

    def test_unreadable_manifest(self):
        self.write("dist/manifest.json", "{")
        self.assertTrue(check(self.root)["errors"])


if __name__ == "__main__":
    suite = unittest.defaultTestLoader.loadTestsFromTestCase(HygieneTest)
    expected = suite.countTestCases()
    result = unittest.TextTestRunner(verbosity=1).run(suite)
    print(f"HYGIENE_SELFTEST read={result.testsRun} expected={expected} missing={expected-result.testsRun}")
    raise SystemExit(not result.wasSuccessful())
