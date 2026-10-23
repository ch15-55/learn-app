"""Positive/negative fixtures for owned-device guard and evidence classification."""
import unittest

from check_device_compatibility import check_output, hierarchy_findings, temporary_settings, validate_owner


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
        self.assertTrue(check_output("OK (2 tests)\n", 2)["accepted"])

    def test_wrong_count_rejected(self):
        self.assertFalse(check_output("OK (1 test)\n", 2)["accepted"])

    def test_incomplete_rejected(self):
        self.assertFalse(check_output("INSTRUMENTATION_CODE: -1", 1)["accepted"])

    def test_failure_rejected(self):
        self.assertFalse(check_output("Tests run: 2, Failures: 1", 2)["accepted"])

    def test_assumption_skip_rejected(self):
        self.assertFalse(check_output("INSTRUMENTATION_STATUS_CODE: -3\nOK (2 tests)", 2)["accepted"])

    def test_ignored_rejected(self):
        self.assertFalse(check_output("INSTRUMENTATION_STATUS_CODE: -4\nOK (2 tests)", 2)["accepted"])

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
