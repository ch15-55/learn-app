"""Targeted 2.0.5 release regression on the dedicated synthetic-data AVD."""
from pathlib import Path
import argparse
import hashlib
import json
import re
import subprocess

ADB = "F:/android-toolchain/sdk/platform-tools/adb.exe"
SERIAL = "emulator-5566"
AVD = "yanxu-independent203-review"

DEFAULT_SUITES = [
    "Deep204ChatTest", "Deep204QuizTest", "Deep204UiTest", "Deep204CapacityTest",
    "ChatSplitMigrationTest", "Deep204MaterialRouteTest",
    "Regression204BoundaryTest", "Regression204QuizEvidenceTest", "Regression204UiTest",
]


def adb(*args, timeout=300):
    result = subprocess.run([ADB, "-s", SERIAL, *map(str, args)], capture_output=True, timeout=timeout)
    output = (result.stdout + result.stderr).decode("utf-8", errors="replace")
    if result.returncode:
        raise RuntimeError(output)
    return output


def owned():
    assert AVD in adb("emu", "avd", "name"), "Dedicated AVD ownership mismatch"


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--apk", type=Path, required=True)
    parser.add_argument("--tests", type=Path, required=True)
    parser.add_argument("--out", type=Path, required=True)
    parser.add_argument("--suite", action="append")
    args = parser.parse_args()
    args.out.mkdir(parents=True, exist_ok=True)
    digest = hashlib.sha256(args.apk.read_bytes()).hexdigest()
    owned()
    print(adb("install", "-r", args.apk), flush=True)
    print(adb("install", "-r", args.tests), flush=True)
    results = []
    for suite in args.suite or DEFAULT_SUITES:
        owned()
        output = adb("shell", "am", "instrument", "-w", "-e", "ownedAvd", AVD,
                     "-e", "class", "cn.yanxu.study." + suite,
                     "cn.yanxu.study.test/androidx.test.runner.AndroidJUnitRunner", timeout=900)
        (args.out / (suite.replace("#", "-") + ".txt")).write_text(output, encoding="utf-8")
        failed = re.search(r"Tests run: (\d+),\s*Failures: (\d+)", output)
        passed = re.search(r"OK \((\d+) tests?\)", output)
        assert failed or passed, "No completed instrumentation result: " + suite + "\n" + output[-1500:]
        item = {"suite": suite, "tests": int((failed or passed)[1]), "failures": int(failed[2]) if failed else 0,
                "failedMethods": re.findall(r"^\d+\) ([^\n]+)", output, re.M)}
        results.append(item)
        print(json.dumps(item), flush=True)
    owned()
    installed = next(line.removeprefix("package:").strip() for line in adb("shell", "pm", "path", "cn.yanxu.study").splitlines() if line.strip().endswith("base.apk"))
    adb("pull", installed, args.out / "installed-base.apk")
    assert hashlib.sha256((args.out / "installed-base.apk").read_bytes()).hexdigest() == digest, "Release APK was replaced during testing"
    summary = {"apkSha256": digest, "avd": AVD, "serial": SERIAL, "suites": results, "paidGenerationCalls": 0,
               "testApkSha256": hashlib.sha256(args.tests.read_bytes()).hexdigest()}
    (args.out / "summary.json").write_text(json.dumps(summary, indent=2), encoding="utf-8")
    remote = "/sdcard/Android/data/cn.yanxu.study/files"
    for name in adb("shell", "ls", remote).splitlines():
        if re.fullmatch(r"[A-Za-z0-9_.-]+", name) and name.startswith(("deep204-", "deep205-", "accept1717-ui-deep204-")):
            adb("pull", remote + "/" + name, args.out / name)
    print("Installed release SHA-256 verified:", digest, flush=True)
    return 1 if any(item["failures"] for item in results) else 0


if __name__ == "__main__":
    raise SystemExit(main())
