"""Positive/negative fixtures for owned-device guard and evidence classification."""
import unittest
import contextlib
import io
import json
import subprocess
import tempfile
from pathlib import Path
from unittest.mock import patch

from check_device_compatibility import ROOT, check_output, hierarchy_findings, main, parse_suites, temporary_settings, validate_owner


def execution(count=2, codes=None, cls="cn.yanxu.study.ExampleTest"):
    blocks = []
    for i, code in enumerate(codes or [0]*count, 1):
        fields = f"INSTRUMENTATION_STATUS: class={cls}\nINSTRUMENTATION_STATUS: test=case{i}\nINSTRUMENTATION_STATUS: numtests={count}\n"
        blocks.extend([fields+"INSTRUMENTATION_STATUS_CODE: 1\n", fields+f"INSTRUMENTATION_STATUS_CODE: {code}\n"])
    return "".join(blocks)+f"OK ({count} tests)\nINSTRUMENTATION_CODE: -1\n"


class CompatibilityTest(unittest.TestCase):
    def test_owned_emulator(self):
        validate_owner("emulator-5790", "yanxu-owned", "yanxu-owned", "1")

    def test_wrong_owner_rejected(self):
        with self.assertRaises(ValueError):
            validate_owner("emulator-5790", "yanxu-owned", "yanxu-other", "1")

    def test_phone_rejected(self):
        with self.assertRaises(ValueError):
            validate_owner("physical-phone", "yanxu-owned", "yanxu-owned", "1")

    def test_non_qemu_rejected(self):
        with self.assertRaises(ValueError):
            validate_owner("emulator-5790", "yanxu-owned", "yanxu-owned", "0")

    def test_positive_execution(self):
        self.assertTrue(check_output(execution(), 2, "cn.yanxu.study.ExampleTest")["accepted"])

    def test_windows_double_carriage_returns(self):
        self.assertTrue(check_output(execution().replace("\n", "\r\r\n"), 2)["accepted"])

    def test_wrong_count_rejected(self):
        self.assertFalse(check_output(execution(1), 2)["accepted"])

    def test_incomplete_rejected(self):
        self.assertFalse(check_output("INSTRUMENTATION_CODE: -1", 1)["accepted"])

    def test_failure_rejected(self):
        self.assertFalse(check_output("Tests run: 2, Failures: 1", 2)["accepted"])

    def test_assumption_skip_rejected(self):
        self.assertFalse(check_output(execution(codes=[0,-3]), 2)["accepted"])

    def test_ignored_rejected(self):
        self.assertFalse(check_output(execution(codes=[0,-4]), 2)["accepted"])

    def test_summary_without_cases_rejected(self):
        self.assertFalse(check_output("OK (2 tests)\nINSTRUMENTATION_CODE: -1\n", 2)["accepted"])

    def test_failed_status_cannot_be_hidden_by_ok(self):
        self.assertFalse(check_output(execution(codes=[0,-2]), 2)["accepted"])

    def test_error_status_cannot_be_hidden_by_ok(self):
        self.assertFalse(check_output(execution(codes=[0,-1]), 2)["accepted"])

    def test_truncated_runner_rejected(self):
        self.assertFalse(check_output(execution().replace("INSTRUMENTATION_CODE: -1", ""), 2)["accepted"])

    def test_wrong_class_rejected(self):
        self.assertFalse(check_output(execution(), 2, "cn.yanxu.study.OtherTest")["accepted"])

    def test_wrong_method_rejected(self):
        self.assertFalse(check_output(execution(1), 1, "cn.yanxu.study.ExampleTest#other")["accepted"])

    def test_missing_case_identity_rejected(self):
        self.assertFalse(check_output(execution().replace("INSTRUMENTATION_STATUS: test=case1\n", ""), 2)["accepted"])

    def test_duplicate_case_rejected(self):
        self.assertFalse(check_output(execution().replace("test=case2", "test=case1"), 2)["accepted"])

    def test_missing_case_start_rejected(self):
        text=execution().replace("INSTRUMENTATION_STATUS_CODE: 1\n", "", 1)
        self.assertFalse(check_output(text, 2)["accepted"])

    def test_suite_preflight(self):
        self.assertEqual([("cn.yanxu.study.ExampleTest#case1",1)], parse_suites(["cn.yanxu.study.ExampleTest#case1=1"]))
        for value in [[], ["bad=2"], ["cn.yanxu.study.ExampleTest=0"],
                      ["cn.yanxu.study.ExampleTest=1", "cn.yanxu.study.ExampleTest=1"]]:
            with self.subTest(value=value), self.assertRaises(ValueError):
                parse_suites(value)

    def test_invalid_later_suite_does_not_contact_device(self):
        args = ["checker", "--adb", "unused", "--serial", "emulator-5790", "--owned-avd", "yanxu-fixture",
                "--apk-sha", "a"*64, "--output", str(ROOT/"build"/"never-created"),
                "--suite", "cn.yanxu.study.ExampleTest=1", "--suite", "bad=1"]
        with patch("sys.argv", args), patch("check_device_compatibility.Device") as device, contextlib.redirect_stderr(io.StringIO()):
            with self.assertRaises(SystemExit) as error:
                main()
            self.assertEqual(2, error.exception.code)
            device.assert_not_called()

    def test_cli_writes_bound_success_evidence(self):
        self.run_cli_fixture(timeout=False)

    def test_cli_timeout_preserves_partial_evidence(self):
        self.run_cli_fixture(timeout=True)

    def test_cli_timeout_after_ok_is_still_not_accepted(self):
        self.run_cli_fixture(timeout=True, complete_timeout=True)

    def run_cli_fixture(self, timeout, complete_timeout=False):
        fixture_root=ROOT/"build"/"device-evidence-hardening-20261024"
        fixture_root.mkdir(parents=True, exist_ok=True)
        with tempfile.TemporaryDirectory(prefix="selftest-", dir=fixture_root) as directory:
            self.assertTrue(Path(directory).resolve().is_relative_to((ROOT/"build").resolve()))
            output=Path(directory)/"evidence"
            args=["checker", "--adb", "unused", "--serial", "emulator-5790", "--owned-avd", "yanxu-fixture",
                  "--apk-sha", "a"*64, "--output", str(output), "--suite", "cn.yanxu.study.ExampleTest=1"]
            partial=execution(1).encode() if complete_timeout else b"INSTRUMENTATION_STATUS: class=cn.yanxu.study.ExampleTest\n"
            def text(*values, **kwargs):
                if values[:3] == ("shell", "am", "instrument"):
                    if timeout:
                        raise subprocess.TimeoutExpired("fixture", 1, output=partial)
                    return execution(1)
                return "33"
            with patch("sys.argv", args), patch("check_device_compatibility.Device") as device, contextlib.redirect_stdout(io.StringIO()):
                device.return_value.apk_sha.return_value="a"*64
                device.return_value.text.side_effect=text
                if timeout:
                    with self.assertRaises(subprocess.TimeoutExpired):
                        main()
                    self.assertEqual(partial, (output/"suite-01.txt").read_bytes())
                    self.assertFalse((output/"summary.json").exists())
                    progress=json.loads((output/"progress.json").read_text())
                    self.assertEqual(1 if complete_timeout else 0, progress["casesRead"])
                    self.assertEqual(1, progress["casesExpected"])
                    self.assertEqual(0 if complete_timeout else 1, progress["casesMissing"])
                    self.assertFalse(progress["rows"][0]["accepted"])
                else:
                    self.assertEqual(0, main())
                    summary=json.loads((output/"summary.json").read_text())
                    self.assertTrue(summary["accepted"])
                    self.assertEqual((1,1,0),(summary["testsRead"],summary["testsExpected"],summary["testsMissing"]))
                    self.assertEqual(1, summary["rows"][0]["casesRead"])
                    self.assertEqual(summary["testApkBefore"], summary["testApkAfter"])

    def test_settings_restore_after_failure(self):
        class FakeDevice:
            state = {("system", "font_scale"): "1.0"}

            def text(self, shell, settings, action, scope, key, *value):
                identity = (scope, key)
                if action == "get":
                    return self.state.get(identity, "null")
                if action == "put":
                    self.state[identity] = value[0]
                else:
                    self.state.pop(identity, None)
                return ""
        device, evidence = FakeDevice(), {}
        with self.assertRaisesRegex(RuntimeError, "intentional"):
            with temporary_settings(device, [("system", "font_scale", "2.0"),
                                             ("system", "user_rotation", "1")], evidence):
                self.assertEqual("2.0", device.state[("system", "font_scale")])
                raise RuntimeError("intentional")
        self.assertEqual({("system", "font_scale"): "1.0"}, device.state)
        self.assertEqual(evidence["before"], evidence["restored"])

    def test_hierarchy_labels_include_descendants(self):
        xml = '<hierarchy><node clickable="true" bounds="[0,0][100,100]"><node text="开始"/></node></hierarchy>'
        result = hierarchy_findings(xml, 100, 100)
        self.assertEqual([], result["unlabeledClickableBounds"])
        self.assertEqual(2, result["nodesRead"])

    def test_android_default_font_normalization(self):
        class DefaultDevice:
            state = "null"

            def text(self, shell, settings, action, scope, key, *value):
                if action == "get":
                    return self.state
                self.state = "1.0" if action == "delete" else value[0]
                return ""
        evidence = {}
        with temporary_settings(DefaultDevice(), [("system", "font_scale", "2.0")], evidence):
            pass
        self.assertEqual(1, len(evidence["normalizedRestores"]))

    def test_wrong_restored_font_still_rejected(self):
        class BrokenDevice:
            reads = 0

            def text(self, shell, settings, action, scope, key, *value):
                if action != "get":
                    return ""
                self.reads += 1
                return "null" if self.reads == 1 else "2.0"
        with self.assertRaisesRegex(RuntimeError, "did not restore"):
            with temporary_settings(BrokenDevice(), [("system", "font_scale", "2.0")], {}):
                pass

    def test_unlabeled_and_outside_detected(self):
        xml = '<hierarchy><node clickable="true" bounds="[0,0][200,200]"/></hierarchy>'
        result = hierarchy_findings(xml, 100, 100)
        self.assertEqual(1, len(result["unlabeledClickableBounds"]))
        self.assertEqual(1, len(result["outsideClickableBounds"]))

    def test_negative_bounds_detected(self):
        result = hierarchy_findings('<hierarchy><node clickable="true" text="按钮" bounds="[-1,0][50,50]"/></hierarchy>', 100, 100)
        self.assertEqual(1, len(result["outsideClickableBounds"]))

    def test_loading_or_foreign_window_is_not_app_coverage(self):
        self.assertEqual(0, hierarchy_findings('<hierarchy><node package="android" clickable="true" text="Allow"/></hierarchy>', 100, 100)["applicationClickablesRead"])
        self.assertEqual(1, hierarchy_findings('<hierarchy><node package="cn.yanxu.study" clickable="true" text="今日"/></hierarchy>', 100, 100)["applicationClickablesRead"])


if __name__ == "__main__":
    suite = unittest.defaultTestLoader.loadTestsFromTestCase(CompatibilityTest)
    expected = suite.countTestCases()
    result = unittest.TextTestRunner(verbosity=1).run(suite)
    print(f"DEVICE_SELFTEST read={result.testsRun} expected={expected} missing={expected-result.testsRun}")
    raise SystemExit(not result.wasSuccessful())
