"""Run synthetic-data probes only on our owned AVD, against the frozen 2.0.2 APK."""
from pathlib import Path
import hashlib
import json
import re
import subprocess
import sys
import time

ROOT = Path(__file__).resolve().parents[2]
WORK = Path("F:/yanxu-acceptance-202-20261019")
ADB = "F:/android-toolchain/sdk/platform-tools/adb.exe"
SERIAL = "emulator-5564"
AVD = "yanxu-independent1717-delivery"
SHA = "30db7b4d5b505c144a1608c7777c17549636a5680b826ee511762eb42ed8ca32"


def adb(*args, timeout=480):
    result = subprocess.run([ADB, "-s", SERIAL, *map(str, args)], capture_output=True, timeout=timeout)
    output = (result.stdout + result.stderr).decode("utf-8", errors="replace")
    if result.returncode:
        raise RuntimeError(output)
    return output


def owned():
    assert AVD in adb("emu", "avd", "name"), "AVD ownership changed; refusing mutation"


def main():
    owned()
    assert hashlib.sha256((WORK / "target.apk").read_bytes()).hexdigest() == SHA
    test = WORK / "source/app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk"
    print(adb("install", "-r", test), flush=True)
    failures = 0
    classes = sys.argv[1:] or ["Acceptance202DeviceTest", "Acceptance202CoreTest", "Acceptance1717ContractTest", "RepositoryIntegrationTest", "PrintPdfDeviceTest", "PaperExamDeviceTest", "BookEntryDeviceTest", "RecoveryDeviceTest", "TaskQuizDeviceTest", "NavigationTest", "PhoneGuardDeviceTest", "Acceptance1717UiTest"]
    for name in classes:
        owned()
        if name == "--reboot-timer":
            before = adb("shell", "settings", "get", "global", "boot_count").strip()
            for stage, method in (("seed", "seedRunningTimer"), ("verify", "verifyAfterRealEmulatorReboot")):
                if stage == "verify":
                    owned()
                    adb("reboot")
                    deadline = time.monotonic() + 150
                    while time.monotonic() < deadline:
                        time.sleep(2)
                        try:
                            if adb("shell", "getprop", "sys.boot_completed", timeout=5).strip() == "1" and adb("shell", "settings", "get", "global", "boot_count", timeout=5).strip() != before:
                                break
                        except (RuntimeError, subprocess.TimeoutExpired):
                            pass
                    else:
                        raise RuntimeError("Owned emulator did not complete a real reboot")
                    owned()
                    adb("shell", "input", "keyevent", "82")
                output = adb("shell", "am", "instrument", "-w", "-e", "rebootTimer", stage, "-e", "class", "cn.yanxu.study.RebootTimerDeviceTest#" + method,
                             "cn.yanxu.study.test/androidx.test.runner.AndroidJUnitRunner")
                (WORK / ("device-reboot-" + stage + ".txt")).write_text(output, encoding="utf-8")
                assert "OK (1 test)" in output, output
                print("REBOOT", stage, "OK (1 test)", flush=True)
            continue
        output = adb("shell", "am", "instrument", "-w", "-e", "ownedAvd", AVD, "-e", "class", "cn.yanxu.study." + name,
                     "cn.yanxu.study.test/androidx.test.runner.AndroidJUnitRunner")
        (WORK / ("device-" + name.replace("#", "-") + ".txt")).write_text(output, encoding="utf-8")
        end = re.search(r"Tests run: (\d+),\s*Failures: (\d+)", output) or re.search(r"OK \((\d+) tests?\)", output)
        if end is None:
            raise RuntimeError("No completed test result: " + output[-1000:])
        if end.lastindex == 2:
            failures += int(end[2])
        print(name, end.group(0) if end else output[-1000:], flush=True)
    owned()
    path = next(line.removeprefix("package:").strip() for line in adb("shell", "pm", "path", "cn.yanxu.study").splitlines() if line.strip().endswith("base.apk"))
    adb("pull", path, WORK / "installed-base.apk")
    actual = hashlib.sha256((WORK / "installed-base.apk").read_bytes()).hexdigest()
    assert actual == SHA, "Installed target was replaced during the audit"
    (WORK / "installed-verification.json").write_text(json.dumps({"sha256": actual, "serial": SERIAL, "avd": AVD,
        "testApkSha256": hashlib.sha256(test.read_bytes()).hexdigest()}, indent=2), encoding="utf-8")
    print("INSTALLED RELEASE HASH VERIFIED", actual, flush=True)
    return 1 if failures else 0


if __name__ == "__main__":
    sys.exit(main())
