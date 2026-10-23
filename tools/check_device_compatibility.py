"""Run declared suites only on an explicitly owned emulator; bind logs to installed APK."""
from __future__ import annotations

import argparse
import hashlib
import json
from pathlib import Path
import re
import subprocess
from contextlib import contextmanager
from datetime import datetime, timezone

from review_release_evidence_20261022 import parse_instrumentation

ROOT = Path(__file__).resolve().parents[1]
PACKAGE = "cn.yanxu.study"


def validate_owner(serial: str, expected: str, actual: str, qemu: str) -> None:
    if not re.fullmatch(r"emulator-\d+", serial) or not expected.startswith("yanxu-"):
        raise ValueError("explicit owned emulator required")
    if expected != actual or qemu.strip() != "1":
        raise ValueError("emulator ownership mismatch")


def check_output(output: str, expected: int) -> dict:
    result = parse_instrumentation(output)
    result["expectedTests"] = expected
    result["accepted"] = (result["complete"] and result["tests"] == expected
                          and result["failures"] == 0 and not result["contradiction"]
                          and "INSTRUMENTATION_FAILED" not in output
                          and not re.search(r"INSTRUMENTATION_STATUS_CODE:\s*-(?:3|4)\b", output))
    return result


def hierarchy_findings(xml: str, width: int, height: int) -> dict:
    import xml.etree.ElementTree as ET
    nodes = list(ET.fromstring(xml).iter("node"))
    unlabeled = []
    outside = []
    clickables = 0
    for node in nodes:
        if node.get("clickable") != "true" or node.get("enabled") == "false":
            continue
        clickables += 1
        labels = [desc.get("text", "").strip() or desc.get("content-desc", "").strip()
                  for desc in node.iter("node")]
        if not any(labels):
            unlabeled.append(node.get("bounds"))
        bounds = re.fullmatch(r"\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]", node.get("bounds", ""))
        if bounds:
            x1, y1, x2, y2 = map(int, bounds.groups())
            if x1 < 0 or y1 < 0 or x2 > width or y2 > height or x1 >= x2 or y1 >= y2:
                outside.append(node.get("bounds"))
    return {"nodesRead": len(nodes), "clickablesRead": clickables,
            "unlabeledClickableBounds": unlabeled, "outsideClickableBounds": outside,
            "scope": "Hierarchy checks only; does not certify spoken output, focus order or all layout."}


class Device:
    def __init__(self, adb: str, serial: str):
        self.adb, self.serial = adb, serial

    def run(self, *args: str, timeout: int = 90) -> bytes:
        result = subprocess.run([self.adb, "-s", self.serial, *args], capture_output=True, timeout=timeout)
        if result.returncode:
            raise RuntimeError(f"adb command failed ({result.returncode})")
        return result.stdout

    def text(self, *args: str, timeout: int = 90) -> str:
        return self.run(*args, timeout=timeout).decode("utf-8", errors="replace").strip()

    def owner(self, expected: str):
        # Reject physical serials before issuing any device commands.
        if not re.fullmatch(r"emulator-\d+", self.serial) or not expected.startswith("yanxu-"):
            raise ValueError("explicit owned emulator required")
        actual = self.text("shell", "getprop", "ro.boot.qemu.avd_name")
        qemu = self.text("shell", "getprop", "ro.kernel.qemu")
        validate_owner(self.serial, expected, actual, qemu)

    def apk_sha(self) -> str:
        output = self.text("shell", "pm", "path", PACKAGE)
        paths = [p.removeprefix("package:") for p in output.splitlines() if p.endswith("/base.apk")]
        if len(paths) != 1 or not re.fullmatch(r"/data/app/[A-Za-z0-9_./+=~-]+/base\.apk", paths[0]):
            raise ValueError("unexpected installed APK path")
        return hashlib.sha256(self.run("exec-out", "cat", paths[0])).hexdigest()


@contextmanager
def temporary_settings(device, changes, evidence):
    """Restore only the declared owned-device settings, including absent keys."""
    original = [(scope, key, device.text("shell", "settings", "get", scope, key))
                for scope, key, _ in changes]
    evidence["before"] = original
    evidence["requested"] = changes
    try:
        for scope, key, value in changes:
            device.text("shell", "settings", "put", scope, key, str(value))
        evidence["applied"] = [(scope, key, device.text("shell", "settings", "get", scope, key))
                               for scope, key, _ in changes]
        yield
    finally:
        for scope, key, value in reversed(original):
            args = ("delete", scope, key) if value == "null" else ("put", scope, key, value)
            device.text("shell", "settings", *args)
        evidence["restored"] = [(scope, key, device.text("shell", "settings", "get", scope, key))
                                for scope, key, _ in changes]
        if evidence["restored"] != original:
            raise RuntimeError("device settings did not restore")


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--adb", required=True)
    parser.add_argument("--serial", required=True)
    parser.add_argument("--owned-avd", required=True)
    parser.add_argument("--apk-sha", required=True)
    parser.add_argument("--output", type=Path, required=True)
    parser.add_argument("--suite", action="append", default=[], help="fully.qualified.Suite=expected_count")
    parser.add_argument("--font-scale", type=float, choices=(1.0, 1.5, 2.0))
    parser.add_argument("--rotation", choices=("0", "1"))
    parser.add_argument("--show-ime-with-hardware-keyboard", choices=("0", "1"))
    args = parser.parse_args()
    if not args.output.resolve().is_relative_to((ROOT / "build").resolve()):
        parser.error("raw evidence must stay under repository build/")
    if args.output.exists():
        parser.error("use a new output directory; never overwrite old evidence")
    device = Device(args.adb, args.serial)
    device.owner(args.owned_avd)
    before = device.apk_sha()
    if before != args.apk_sha.lower():
        parser.error("installed APK identity differs")
    args.output.mkdir(parents=True)
    rows, settings = [], {}
    changes = []
    if args.font_scale is not None:
        changes.append(("system", "font_scale", str(args.font_scale)))
    if args.rotation is not None:
        changes.extend([("system", "accelerometer_rotation", "0"), ("system", "user_rotation", args.rotation)])
    if args.show_ime_with_hardware_keyboard is not None:
        changes.append(("secure", "show_ime_with_hard_keyboard", args.show_ime_with_hardware_keyboard))
    try:
        with temporary_settings(device, changes, settings):
            for index, suite in enumerate(args.suite):
                name, count = suite.rsplit("=", 1)
                if not re.fullmatch(r"cn\.yanxu\.study\.[A-Za-z0-9_.$#]+", name) or int(count) < 1:
                    parser.error("invalid suite declaration")
                output = device.text("shell", "am", "instrument", "-w", "-r", "-e", "ownedAvd", args.owned_avd,
                                     "-e", "class", name, f"{PACKAGE}.test/androidx.test.runner.AndroidJUnitRunner", timeout=300)
                log = f"suite-{index+1:02d}.txt"
                (args.output / log).write_text(output+"\n", encoding="utf-8")
                rows.append({"suite": name, "log": log, **check_output(output, int(count))})
    finally:
        (args.output / "settings.json").write_text(json.dumps(settings, indent=2)+"\n", encoding="utf-8")
    after = device.apk_sha()
    result = {"createdAt": datetime.now(timezone.utc).isoformat(), "ownedAvd": args.owned_avd,
              "api": device.text("shell", "getprop", "ro.build.version.sdk"),
              "apkBefore": before, "apkAfter": after, "suitesRead": len(rows),
              "suitesExpected": len(args.suite), "rows": rows,
              "accepted": bool(rows) and before == after and all(r["accepted"] for r in rows),
              "scope": "Owned emulator only; not physical-device or actual student learning validation."}
    (args.output / "summary.json").write_text(json.dumps(result, ensure_ascii=False, indent=2)+"\n", encoding="utf-8")
    print(json.dumps({"suitesRead": len(rows), "suitesExpected": len(args.suite),
                      "tests": sum(r["tests"] or 0 for r in rows), "accepted": result["accepted"]}))
    return 0 if result["accepted"] else 1


if __name__ == "__main__":
    raise SystemExit(main())
