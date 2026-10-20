"""Frozen-release deep audit. Mutations are restricted to a dedicated synthetic AVD."""
from pathlib import Path
import argparse
import hashlib
import json
import re
import subprocess
import time
import xml.etree.ElementTree as ET

WORK = Path("F:/yanxu-deep-audit-204-20261020")
ADB = "F:/android-toolchain/sdk/platform-tools/adb.exe"
SERIAL = "emulator-5566"
AVD = "yanxu-independent203-review"
SHA = "3e1b8ef2f57d9e927a4c6b44728c13c6bd36c993870ae38baec8302bb08709bd"
OLD_SHA = "95749e21acfbe058c343dc40a224782dc3fed88701a7183b2ba9ed9d220bde11"


def adb(*args, timeout=600):
    result = subprocess.run([ADB, "-s", SERIAL, *map(str, args)], capture_output=True, timeout=timeout)
    output = (result.stdout + result.stderr).decode("utf-8", errors="replace")
    if result.returncode:
        raise RuntimeError(output[-5000:])
    return output


def owned():
    assert AVD in adb("emu", "avd", "name"), "AVD identity mismatch: refusing mutation"


def collect(out):
    remote = "/sdcard/Android/data/cn.yanxu.study/files"
    destination = out / "device-files"
    destination.mkdir(exist_ok=True)
    for name in adb("shell", "ls", remote).splitlines():
        name = name.strip()
        if re.fullmatch(r"[A-Za-z0-9_.-]+", name) and (name.startswith("deep204-") or "-deep204-" in name):
            adb("pull", remote + "/" + name, destination / name)


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--out", default="run", help="new output subdirectory")
    parser.add_argument("--suite", action="append")
    parser.add_argument("--stages", action="store_true", help="also execute real APK upgrade and emulator reboot")
    args = parser.parse_args()
    assert Path(args.out).name == args.out
    out = WORK / args.out
    out.mkdir(exist_ok=False)
    target = WORK / "target.apk"
    assert hashlib.sha256(target.read_bytes()).hexdigest() == SHA
    tests = WORK / "source/app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk"
    owned()
    print(adb("install", "-r", target), flush=True)
    print(adb("install", "-r", tests), flush=True)
    results = []
    xmls = list((WORK / "source/app/build/test-results/testDebugUnitTest").glob("TEST-*.xml"))
    summary = {"version": "2.0.4", "versionCode": 47, "apkSha256": SHA, "avd": AVD, "serial": SERIAL,
               "testApkSha256": hashlib.sha256(tests.read_bytes()).hexdigest(), "suites": results,
               "unit": {k: sum(int(ET.parse(f).getroot().get(k, 0)) for f in xmls) for k in ["tests", "failures", "errors", "skipped"]},
               "paidGenerationCalls": 0, "sourceCommit": "4a08464ec9358e5c6a0aa93ce71374efec3d31d8"}

    def run(suite, **arguments):
        owned()
        extra = [value for key, value in arguments.items() for value in ("-e", key, value)]
        started = time.monotonic()
        output = adb("shell", "am", "instrument", "-w", "-e", "ownedAvd", AVD, *extra,
                     "-e", "class", "cn.yanxu.study." + suite,
                     "cn.yanxu.study.test/androidx.test.runner.AndroidJUnitRunner")
        (out / (suite.replace("#", "-") + ".txt")).write_text(output, encoding="utf-8")
        failed = re.search(r"Tests run: (\d+),\s*Failures: (\d+)", output)
        passed = re.search(r"OK \((\d+) tests?\)", output)
        item = {"suite": suite, "tests": int((failed or passed)[1]) if failed or passed else 0,
                "failures": int(failed[2]) if failed else 0 if passed else 1,
                "completed": bool(failed or passed), "seconds": round(time.monotonic() - started, 2),
                "failedMethods": re.findall(r"^\d+\) ([^\n\r]+)", output, re.M), "arguments": arguments}
        results.append(item)
        (out / "summary.json").write_text(json.dumps(summary, indent=2), encoding="utf-8")
        print(json.dumps(item), flush=True)

    for suite in args.suite or ["Deep204ChatTest", "Deep204QuizTest", "Deep204UiTest",
                               "Regression204BoundaryTest", "Regression204UiTest", "Regression204QuizEvidenceTest",
                               "Acceptance1717UiTest", "Acceptance1717ContractTest", "Acceptance202DeviceTest", "Acceptance202CoreTest",
                               "Remediation203DeviceTest", "Remediation203UiTest", "ScheduleDeviceTest", "RecoveryDeviceTest",
                               "AppReliability1715DeviceTest", "SecondRemediationDeviceTest", "PrintPdfDeviceTest", "PaperExamDeviceTest",
                               "StudyFlowDeviceTest", "TaskQuizDeviceTest", "NavigationTest"]:
        run(suite)
    collect(out)
    if args.stages:
        # The owned AVD contains only synthetic fixtures. Never downgrade/clear a personal device.
        old = Path("F:/yanxu-acceptance-203-20261019/target.apk")
        assert hashlib.sha256(old.read_bytes()).hexdigest() == OLD_SHA
        owned()
        print(adb("uninstall", "cn.yanxu.study"), flush=True)
        print(adb("install", old), flush=True)
        run("Deep204UpgradeTest#seedOn203", upgradeStage="seed")
        owned()
        print(adb("install", "-r", target), flush=True)
        run("Deep204UpgradeTest#verifyOn204", upgradeStage="verify")
        run("PhoneGuardDeviceTest")
        run("RebootTimerDeviceTest#seedRunningTimer", rebootTimer="seed")
        owned()
        adb("reboot")
        deadline = time.monotonic() + 180
        while time.monotonic() < deadline:
            try:
                if adb("shell", "getprop", "sys.boot_completed", timeout=10).strip() == "1":
                    break
            except RuntimeError:
                pass
            time.sleep(2)
        else:
            raise RuntimeError("Owned AVD reboot did not complete")
        run("RebootTimerDeviceTest#verifyAfterRealEmulatorReboot", rebootTimer="verify")
        collect(out)
    # Capacity fixture can poison a whole-row cursor; it owns and clears only synthetic data.
    if not args.suite:
        run("Deep204CapacityTest")
        collect(out)
    owned()
    base = next(line.removeprefix("package:").strip() for line in adb("shell", "pm", "path", "cn.yanxu.study").splitlines() if line.strip().endswith("base.apk"))
    adb("pull", base, out / "installed-base.apk")
    assert hashlib.sha256((out / "installed-base.apk").read_bytes()).hexdigest() == SHA
    summary["installedReleaseVerified"] = True
    (out / "summary.json").write_text(json.dumps(summary, indent=2), encoding="utf-8")
    print("RELEASE VERIFIED", SHA, flush=True)
    return 1 if any(item["failures"] for item in results) else 0


if __name__ == "__main__":
    raise SystemExit(main())
