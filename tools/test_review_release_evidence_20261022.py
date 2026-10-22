"""Positive and deliberately broken fixtures, kept inside repository build/."""
import hashlib
import json
import tempfile
import unittest
from pathlib import Path

from review_release_evidence_20261022 import ROOT, parse_instrumentation, read_unit_xml, review


class ReviewEvidenceTest(unittest.TestCase):
    def setUp(self):
        (ROOT / "build").mkdir(exist_ok=True)
        self.temp = tempfile.TemporaryDirectory(prefix="evidence-selftest-", dir=ROOT / "build")
        self.addCleanup(self.temp.cleanup)
        self.base = Path(self.temp.name)
        self.validation = self.base / "validation"
        self.validation.mkdir()
        self.apk = self.base / "synthetic.apk"
        self.apk.write_bytes(b"not-a-real-apk-consistency-fixture")
        digest = hashlib.sha256(self.apk.read_bytes()).hexdigest()
        self.manifest = {"version": "fixture", "versionCode": 1, "sha256": digest,
                         "bytes": self.apk.stat().st_size, "questionAssetsChanged": False,
                         "tests": {"unit": 1, "unitClasses": 1, "unitFailed": 0,
                                   "unitSkipped": 0, "device": 1, "deviceSuites": 1}}
        self.manifest_path = self.base / "manifest.json"
        self.xml = self.validation / "TEST-fixture.xml"
        self.xml.write_text('<testsuite name="fixture" tests="1" failures="0" errors="0" skipped="0"><testcase name="a"/></testsuite>')
        self.output = self.validation / "device-a.txt"
        self.output.write_text("cn.fixture.A:.\nOK (1 test)\n")
        self.evidence = {"variant": "release", "apkSha256": digest,
                         "installedBaseApkSha256": digest, "outputFile": self.output.name}
        self.evidence_path = self.validation / "device-a.json"

    def run_review(self):
        self.manifest_path.write_text(json.dumps(self.manifest))
        self.evidence_path.write_text(json.dumps(self.evidence))
        return review(self.manifest_path, self.apk, self.validation, [self.base])

    def codes(self):
        return {f["code"] for f in self.run_review()["findings"]}

    def test_consistent_positive_fixture(self):
        result = self.run_review()
        self.assertEqual([], result["findings"])
        self.assertEqual(1, result["unitActual"]["tests"])

    def test_wrong_apk_hash_rejected(self):
        self.manifest["sha256"] = "0" * 64
        self.assertIn("APK_HASH_MISMATCH", self.codes())

    def test_unit_declared_count_does_not_hide_missing_case(self):
        self.xml.write_text('<testsuite tests="653"><testcase name="one"/></testsuite>')
        self.assertIn("UNIT_XML_COUNT_MISMATCH", self.codes())

    def test_instrumentation_error_and_summary_deduplicated(self):
        text = "Error in bad(cn.fixture.A):\n1) bad(cn.fixture.A)\nTests run: 2,  Failures: 1"
        result = parse_instrumentation(text)
        self.assertEqual(["cn.fixture.A#bad"], result["failedMethods"])
        self.assertEqual(1, result["failures"])

    def test_ok_after_error_is_not_green(self):
        self.assertTrue(parse_instrumentation("Error in bad(cn.fixture.A):\nOK (1 test)")["contradiction"])

    def test_incomplete_log_not_green(self):
        self.assertFalse(parse_instrumentation("cn.fixture.A:.")["complete"])

    def test_wrong_device_identity_rejected(self):
        self.evidence["installedBaseApkSha256"] = "0" * 64
        self.assertIn("DEVICE_IDENTITY_MISMATCH", self.codes())

    def test_failed_run_cannot_be_counted_as_green(self):
        self.output.write_text("1) bad(cn.fixture.A)\nTests run: 1,  Failures: 1")
        self.assertIn("DECLARED_DEVICE_RUN_FAILED", self.codes())

    def test_unit_failure_nodes_are_checked(self):
        self.xml.write_text('<testsuite tests="1" failures="1"><testcase name="a"><failure message="fixture"/></testcase></testsuite>')
        self.manifest["tests"]["unitFailed"] = 1
        self.assertIn("UNIT_TEST_FAILURES", self.codes())

    def test_provenance_conflict_detected(self):
        (self.validation / "provenance.json").write_text('{"questionAssetsChanged": true}')
        self.assertIn("QUESTION_ASSET_PROVENANCE_CONFLICT", self.codes())

    def test_supplemental_failure_not_added_to_release_denominator(self):
        (self.base / "device-other.txt").write_text("1) bad(cn.fixture.B)\nTests run: 4,  Failures: 1")
        result = self.run_review()
        self.assertEqual(1, result["coverage"]["deviceExecutions"])
        self.assertFalse(result["supplementalUnboundFailures"][0]["identityBound"])
        self.assertEqual(0, result["errors"])

    def test_duplicate_output_not_counted_twice(self):
        (self.validation / "device-duplicate.json").write_text(json.dumps(self.evidence))
        result = self.run_review()
        self.assertIn("DUPLICATED_DEVICE_OUTPUT", {f["code"] for f in result["findings"]})
        self.assertEqual(1, result["coverage"]["deviceExecutions"])

    def test_output_escape_rejected(self):
        self.evidence["outputFile"] = "../device-outside.txt"
        self.assertIn("INVALID_DEVICE_OUTPUT_PATH", self.codes())

    def test_signature_false_is_false(self):
        (self.validation / "signature.txt").write_text("Verified using v1 scheme (JAR signing): false")
        self.manifest["signing"] = {"v1": False}
        self.assertNotIn("SIGNATURE_FLAG_MISMATCH", self.codes())
        self.manifest["signing"]["v1"] = True
        self.assertIn("SIGNATURE_FLAG_MISMATCH", self.codes())

    def test_previous_release_must_differ(self):
        self.manifest["previousReleaseSha256"] = self.manifest["sha256"]
        self.assertIn("PREVIOUS_SELF_REFERENCE", self.codes())

    def test_nested_suites_not_double_counted(self):
        self.xml.write_text('<testsuites><testsuite name="parent"><testsuite name="child" tests="1"><testcase name="x"/></testsuite></testsuite></testsuites>')
        self.assertEqual(1, read_unit_xml(self.xml)["tests"])


if __name__ == "__main__":
    unittest.main(verbosity=2)
