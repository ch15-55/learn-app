"""Review the frozen 2.0.3 release on a newly created, strictly owned emulator."""
from pathlib import Path
import hashlib
import json
import re
import subprocess
import sys

ROOT = Path(__file__).resolve().parents[2]
WORK = Path("F:/yanxu-acceptance-203-20261019")
ADB = "F:/android-toolchain/sdk/platform-tools/adb.exe"
SERIAL = "emulator-5566"
AVD = "yanxu-independent203-review"
SHA = "95749e21acfbe058c343dc40a224782dc3fed88701a7183b2ba9ed9d220bde11"


def adb(*args, timeout=240):
    result = subprocess.run([ADB, "-s", SERIAL, *map(str, args)], capture_output=True, timeout=timeout)
    text = (result.stdout + result.stderr).decode("utf-8", errors="replace")
    if result.returncode:
        raise RuntimeError(text)
    return text


def owned():
    assert AVD in adb("emu", "avd", "name"), "AVD ownership changed; refusing mutation"


def collect():
    owned()
    remote = "/sdcard/Android/data/cn.yanxu.study/files"
    destination = WORK / "device-files"
    destination.mkdir(exist_ok=True)
    for name in adb("shell", "ls", remote).splitlines():
        name = name.strip()
        if re.fullmatch(r"[A-Za-z0-9_.-]+", name) and name.startswith(("audit203-", "accept1717-ui-c61-after-resume")):
            adb("pull", remote + "/" + name, destination / name)


def main():
    owned()
    assert hashlib.sha256((WORK / "target.apk").read_bytes()).hexdigest() == SHA
    tests = WORK / "source/app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk"
    print(adb("install", "-r", tests), flush=True)
    failures = 0
    results = []
    suites = sys.argv[1:] or ["Chat203BoundaryTest", "Acceptance202DeviceTest", "Acceptance202CoreTest", "Acceptance1717ContractTest",
                              "Remediation203DeviceTest", "Remediation203UiTest", "Acceptance1717UiTest#C61_toolUseCannotRemainIndependentQuizEvidence"]
    for name in suites:
        owned()
        text = adb("shell", "am", "instrument", "-w", "-e", "ownedAvd", AVD, "-e", "class", "cn.yanxu.study." + name,
                   "cn.yanxu.study.test/androidx.test.runner.AndroidJUnitRunner")
        file = WORK / ("device-" + name.replace("#", "-") + ".txt")
        file.write_text(text, encoding="utf-8")
        failed = re.search(r"Tests run: (\d+),\s*Failures: (\d+)", text)
        passed = re.search(r"OK \((\d+) tests?\)", text)
        assert failed or passed, "No completed result: " + name + "\n" + text[-1500:]
        count = int((failed or passed)[1])
        bad = int(failed[2]) if failed else 0
        failures += bad
        results.append({"suite": name, "tests": count, "failures": bad,
                        "failedMethods": re.findall(r"^\d+\) ([^\n]+)", text, re.M)})
        print(name, "tests=" + str(count), "failures=" + str(bad), flush=True)
    owned()
    path = next(line.removeprefix("package:").strip() for line in adb("shell", "pm", "path", "cn.yanxu.study").splitlines() if line.strip().endswith("base.apk"))
    adb("pull", path, WORK / "installed-base.apk")
    actual = hashlib.sha256((WORK / "installed-base.apk").read_bytes()).hexdigest()
    assert actual == SHA, "The target release was replaced"
    (WORK / "results.json").write_text(json.dumps({"apkSha256": actual, "avd": AVD, "serial": SERIAL, "suites": results,
        "testApkSha256": hashlib.sha256(tests.read_bytes()).hexdigest(), "paidGenerationCalls": 0}, indent=2), encoding="utf-8")
    collect()
    print("INSTALLED RELEASE HASH VERIFIED", actual, flush=True)
    return 1 if failures else 0


if __name__ == "__main__":
    sys.exit(main())
