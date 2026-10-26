#!/usr/bin/env python3
"""发行门禁自测：一个合格例 + 若干"缺证据/错哈希/假通过"反例。

目的：证明 `tools/package_validation.py` 的门禁**仍会拒绝错误输入**，
而不是被改写成"什么都放行"。只测纯 Python 的证据校验逻辑，不碰真实 APK。

跑法：python tools/test_package_validation.py
输出带覆盖计数（cases / passed / rejected）。
"""
from __future__ import annotations
import json, shutil, sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / "tools"))
try:
    sys.stdout.reconfigure(encoding="utf-8")
except Exception:
    pass
import package_validation as pv  # noqa: E402

WORK = ROOT / "build" / "package-validation-selftest"
SHA = "a" * 64


def write(path: Path, text: str) -> Path:
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(text, encoding="utf-8")
    return path


def device_fixture(root: Path, **overrides) -> Path:
    """一套合格的分套件设备证据（release 变体，含一份进程重启阶段）。"""
    out = write(root / "device-suite-a.txt", "INSTRUMENTATION_STATUS: class=cn.yanxu.study.SuiteA\nOK (7 tests)\n")
    meta = {
        "suite": "cn.yanxu.study.SuiteA", "variant": "release", "apkSha256": SHA,
        "installedBaseApkSha256": SHA, "device": "yanxu-live-reflow (emulator-5762)",
        "runId": "am instrument -w -e class cn.yanxu.study.SuiteA",
        "outputFile": out.name,
    }
    meta.update(overrides)
    write(root / "device-suite-a.json", json.dumps(meta, ensure_ascii=False, indent=2))
    return root


def restart_fixture(root: Path, **overrides) -> Path:
    out = write(root / "device-restart-phase2.txt", "OK (3 tests)\n")
    meta = {
        "suite": "cn.yanxu.study.RestartSuite", "phase": "phase2", "variant": "release",
        "apkSha256": SHA, "installedBaseApkSha256": SHA, "device": "yanxu-live-reflow (emulator-5762)",
        "runId": "am instrument -w -e class cn.yanxu.study.RestartSuite#phase2",
        "outputFile": out.name, "processRestart": True,
        "killCommand": "adb -s emulator-5762 shell am force-stop cn.yanxu.study",
        "pidBefore": "1234", "pidAfter": "5678",
    }
    meta.update(overrides)
    write(root / "device-restart-phase2.json", json.dumps(meta, ensure_ascii=False, indent=2))
    return root


def upgrade_fixture(root: Path, **overrides) -> Path:
    data = {
        "fromVersion": "2.0.17 / versionCode 60",
        "fromSha256": "b" * 64, "toSha256": SHA,
        "installCommand": "adb -s emulator-5762 install -r <apk>",
        "device": "yanxu-live-reflow (emulator-5762)",
        "firstInstallTimeBefore": "2026-10-21 13:12:15",
        "firstInstallTimeAfter": "2026-10-21 13:12:15",
        "dataChecks": [{"name": "任务与状态", "passed": True}, {"name": "成绩", "passed": True}],
    }
    data.update(overrides)
    write(root / "upgrade.json", json.dumps(data, ensure_ascii=False, indent=2))
    return root


def control_fixture(root: Path, cases: list[str], apk_sha: str = "e" * 64) -> Path:
    """对照变体上的失败运行（同一批已提交测试在另一个变体上失败）。"""
    body = "Tests run: 6,  Failures: 2\nFAILURES!!!\n"
    for i, name in enumerate(cases, start=1):
        body += f"{i}) {name}(cn.yanxu.study.ParallelPdfReadingComfortTest)\n"
    out = write(root / "device-pdf-control-debug.txt", body)
    write(root / "device-pdf-control-debug.json", json.dumps({
        "suite": "cn.yanxu.study.ParallelPdfReadingComfortTest", "role": "variantControl",
        "variant": "debug", "apkSha256": apk_sha, "installedBaseApkSha256": apk_sha,
        "device": "yanxu-live-reflow (emulator-5762)",
        "runId": "am instrument -w -e class cn.yanxu.study.ParallelPdfReadingComfortTest",
        "outputFile": out.name,
    }, ensure_ascii=False, indent=2))
    return root


def failing_candidate_fixture(root: Path, cases: list[str], control: str | None, **triage_overrides) -> Path:
    body = "Tests run: 13,  Failures: 1\nFAILURES!!!\n"
    for i, name in enumerate(cases, start=1):
        body += f"{i}) {name}(cn.yanxu.study.ParallelPdfReadingComfortTest)\n"
    out = write(root / "device-pdf-release.txt", body)
    triage = {"failingCases": cases, "rootCause": "夹具顺序相关 + 一条与产品契约矛盾的助手断言",
              "variantControl": {"variant": "debug", "evidenceFile": "device-pdf-control-debug.txt"}}
    triage.update(triage_overrides)
    write(root / "device-pdf-release.json", json.dumps({
        "suite": "cn.yanxu.study.ParallelPdfReadingComfortTest", "variant": "release",
        "apkSha256": SHA, "installedBaseApkSha256": SHA,
        "device": "yanxu-live-reflow (emulator-5762)",
        "runId": "am instrument -w -e class cn.yanxu.study.ParallelPdfReadingComfortTest",
        "outputFile": out.name, "triage": triage,
    }, ensure_ascii=False, indent=2))
    return root


def main() -> int:
    if WORK.exists():
        shutil.rmtree(WORK)
    cases = []

    # 正例
    d = device_fixture(WORK / "ok-device")
    problems, summary = pv.validate_device_evidence(d, SHA)
    cases.append(("正例-分套件设备证据", problems == [] and summary["deviceTests"] == 7, problems))

    d = restart_fixture(WORK / "ok-restart")
    problems, _ = pv.validate_device_evidence(d, SHA)
    cases.append(("正例-进程重启阶段", problems == [], problems))

    d = upgrade_fixture(WORK / "ok-upgrade")
    problems, _ = pv.validate_upgrade_evidence(d, SHA)
    cases.append(("正例-覆盖升级证据", problems == [], problems))

    # 反例
    d = device_fixture(WORK / "bad-missing-output")
    (d / "device-suite-a.txt").unlink()
    problems, _ = pv.validate_device_evidence(d, SHA)
    cases.append(("反例-原始输出缺失", any("原始输出不存在" in p for p in problems), problems))

    d = device_fixture(WORK / "bad-apk-sha")
    problems, _ = pv.validate_device_evidence(d, "c" * 64)
    cases.append(("反例-候选包哈希不符", any("apkSha256" in p for p in problems), problems))

    d = device_fixture(WORK / "bad-installed-sha")
    problems, _ = pv.validate_device_evidence(d, SHA)
    meta = json.loads((d / "device-suite-a.json").read_text(encoding="utf-8"))
    meta["installedBaseApkSha256"] = "d" * 64
    write(d / "device-suite-a.json", json.dumps(meta, ensure_ascii=False, indent=2))
    problems, _ = pv.validate_device_evidence(d, SHA)
    cases.append(("反例-设备 base.apk 摘要不符", any("base.apk" in p for p in problems), problems))

    d = device_fixture(WORK / "bad-failures")
    write(d / "device-suite-a.txt", "FAILURES!!!\nTests run: 7,  Failures: 1\n")
    problems, _ = pv.validate_device_evidence(d, SHA)
    cases.append(("反例-输出里有失败标记", any("失败标记" in p for p in problems), problems))

    d = device_fixture(WORK / "bad-no-ok")
    write(d / "device-suite-a.txt", "INSTRUMENTATION_STATUS: class=cn.yanxu.study.SuiteA\n")
    problems, _ = pv.validate_device_evidence(d, SHA)
    cases.append(("反例-输出里没有 OK(n tests)", any("OK (n tests)" in p for p in problems), problems))

    d = restart_fixture(WORK / "bad-same-pid", pidBefore="1234", pidAfter="1234")
    problems, _ = pv.validate_device_evidence(d, SHA)
    cases.append(("反例-杀进程前后 PID 相同", any("PID" in p for p in problems), problems))

    d = restart_fixture(WORK / "bad-no-kill", killCommand="adb -s emulator-5762 shell am kill cn.yanxu.study")
    problems, _ = pv.validate_device_evidence(d, SHA)
    cases.append(("反例-没有宿主机 force-stop", any("force-stop" in p for p in problems), problems))

    problems, _ = pv.validate_upgrade_evidence(WORK / "missing-upgrade", SHA)
    cases.append(("反例-缺覆盖升级证据", any("缺少覆盖升级证据" in p for p in problems), problems))

    d = upgrade_fixture(WORK / "bad-upgrade-data",
                        dataChecks=[{"name": "任务与状态", "passed": True},
                                    {"name": "成绩", "passed": False}])
    problems, _ = pv.validate_upgrade_evidence(d, SHA)
    cases.append(("反例-升级后数据核对失败",
                  any("代表数据核对失败" in p for p in problems), problems))

    d = upgrade_fixture(WORK / "bad-upgrade-uninstall",
                        installCommand="adb -s emulator-5762 uninstall cn.yanxu.study && adb install <apk>")
    problems, _ = pv.validate_upgrade_evidence(d, SHA)
    cases.append(("反例-升级用了 uninstall", any("uninstall" in p for p in problems), problems))

    d = upgrade_fixture(WORK / "bad-upgrade-reinstall", firstInstallTimeAfter="2026-10-21 20:00:00")
    problems, _ = pv.validate_upgrade_evidence(d, SHA)
    cases.append(("反例-安装时间变了不是覆盖升级",
                  any("firstInstallTime" in p for p in problems), problems))

    # 带对照证据的失败套件：登记但不当作通过
    d = failing_candidate_fixture(WORK / "ok-triage", ["p04_损坏文件给出可理解错误并能返回"], None)
    control_fixture(d, ["p04_损坏文件给出可理解错误并能返回"])
    problems, summary = pv.validate_device_evidence(d, SHA)
    triaged = summary.get("triagedSuites", [])
    cases.append(("正例-失败套件带对照证据被登记而非放行",
                  problems == [] and len(triaged) == 1, problems))

    d = failing_candidate_fixture(WORK / "bad-triage-no-control", ["p04_损坏文件给出可理解错误并能返回"], None)
    problems, _ = pv.validate_device_evidence(d, SHA)
    cases.append(("反例-登记失败但没有对照证据", any("对照" in p or "失败标记" in p for p in problems), problems))

    d = failing_candidate_fixture(WORK / "bad-triage-mismatch", ["p04_损坏文件给出可理解错误并能返回"], None)
    control_fixture(d, ["p04_完全不同的用例"])
    problems, _ = pv.validate_device_evidence(d, SHA)
    cases.append(("反例-登记的失败用例未被对照覆盖", any("未被对照证据覆盖" in p for p in problems), problems))

    d = failing_candidate_fixture(WORK / "ok-triage-superset", ["p04_损坏文件给出可理解错误并能返回"], None)
    control_fixture(d, ["p04_完全不同的用例", "p04_损坏文件给出可理解错误并能返回"])
    problems, _ = pv.validate_device_evidence(d, SHA)
    cases.append(("正例-对照失败更多也接受（夹具更不稳）", problems == [], problems))

    d = failing_candidate_fixture(WORK / "bad-triage-same-apk", ["p04_损坏文件给出可理解错误并能返回"], None)
    control_fixture(d, ["p04_损坏文件给出可理解错误并能返回"], apk_sha=SHA)
    problems, _ = pv.validate_device_evidence(d, SHA)
    cases.append(("反例-对照证据与候选包是同一个包", any("同一个包" in p for p in problems), problems))

    # 单测与 lint 的门禁
    unit_dir = WORK / "unit" / "test-results" / "testDebugUnitTest"
    write(unit_dir / "TEST-demo.xml",
          '<?xml version="1.0" encoding="UTF-8"?><testsuite name="demo" tests="3" failures="0" errors="0" skipped="0"></testsuite>')
    problems, unit = pv.validate_unit_results(WORK / "unit")
    cases.append(("正例-JVM 单测结果", problems == [] and unit["tests"] == 3, problems))

    write(unit_dir / "TEST-bad.xml",
          '<?xml version="1.0" encoding="UTF-8"?><testsuite name="bad" tests="1" failures="1" errors="0" skipped="0"></testsuite>')
    problems, _ = pv.validate_unit_results(WORK / "unit")
    cases.append(("反例-单测有失败", any("失败/错误" in p for p in problems), problems))
    (unit_dir / "TEST-bad.xml").unlink()

    lint_dir = WORK / "lint" / "intermediates" / "lint_intermediate_text_report" / "debug" / "lintReportDebug"
    write(lint_dir / "lint-results-debug.txt", "0 errors, 3 warnings\n")
    problems, lint = pv.validate_lint(WORK / "lint")
    cases.append(("正例-lint 无 error", problems == [] and lint["errors"] == 0, problems))

    write(lint_dir / "lint-results-debug.txt", "2 errors, 1 warnings\n")
    problems, _ = pv.validate_lint(WORK / "lint")
    cases.append(("反例-lint 有 error", any("lint 有" in p for p in problems), problems))

    true_sig = "Verified using v1 scheme (JAR signing): true\nVerified using v2 scheme (APK Signature Scheme v2): true\nVerified using v3 scheme (APK Signature Scheme v3): true\n"
    false_sig = "Verified using v1 scheme (JAR signing): false\nVerified using v2 scheme (APK Signature Scheme v2): true\nVerified using v3 scheme (APK Signature Scheme v3): false\n"
    flags = pv.signing_flags(true_sig)
    cases.append(("正例-v1 为 true 时标记为真", flags["v1"] is True and flags["v2"] is True and flags["v3"] is True, flags))
    flags = pv.signing_flags(false_sig)
    cases.append(("反例-v1 行写 false 时不能记成已签名", flags["v1"] is False and flags["v2"] is True and flags["v3"] is False, flags))
    flags = pv.signing_flags("Verified using v2 scheme (APK Signature Scheme v2): true\n")
    cases.append(("反例-缺 v1 行记为 false", flags["v1"] is False and flags["v3"] is False, flags))

    current = "b" * 64
    older = "a" * 64
    newer = "c" * 64
    prev_sha, prev_text, history = pv.previous_release(
        {"version": "2.0.18", "versionCode": 61, "sha256": older, "bytes": 10, "builtAt": "t", "sourceCommit": "abc", "history": []},
        current)
    cases.append(("正例-不同包升级指向上一版", prev_sha == older and prev_text.startswith("2.0.18") and history[-1]["sha256"] == older, history))
    again_sha, _, again_history = pv.previous_release(
        {"version": "2.0.19", "versionCode": 62, "sha256": current, "history": history},
        current)
    cases.append(("正例-同包重复发行不自指且历史去重",
                  again_sha == older and all(item.get("sha256") != current for item in again_history)
                  and sum(1 for item in again_history if item.get("sha256") == older) == 1,
                  again_history))
    self_sha, self_text, self_history = pv.previous_release(
        {"version": "2.0.19", "versionCode": 62, "sha256": current,
         "history": [{"version": "2.0.18", "versionCode": 61, "sha256": older},
                     {"version": "2.0.19", "versionCode": 62, "sha256": current}]},
        current)
    cases.append(("反例-清单已自指时修回真实上一版",
                  self_sha == older and self_text.startswith("2.0.18") and all(item.get("sha256") != current for item in self_history),
                  self_history))
    empty_sha, empty_text, empty_history = pv.previous_release({}, newer)
    cases.append(("反例-没有上一版证据时不编造", empty_sha is None and empty_text is None and empty_history == [], empty_history))

    problems, value = pv.question_assets_changed({"questionAssetsChanged": True})
    cases.append(("正例-题库变动声明为 true", problems == [] and value is True, problems))
    problems, value = pv.question_assets_changed({"questionAssetsChanged": False})
    cases.append(("正例-题库变动声明为 false", problems == [] and value is False, problems))
    problems, value = pv.question_assets_changed({})
    cases.append(("反例-缺少题库变动声明", bool(problems) and value is None, problems))
    problems, value = pv.question_assets_changed({"questionAssetsChanged": "false"})
    cases.append(("反例-题库变动声明不是布尔", bool(problems) and value is None, problems))
    scope = pv.REAL_GENERATION_SCOPE
    cases.append(("正例-真实模型范围只声明本门禁没调用", "没有生成请求" in scope and "没有调用真实模型" in scope, scope))
    cases.append(("反例-真实模型范围不写死旧功能清单", "只改排程口径" not in scope and "PDF 舒适阅读" not in scope, scope))

    cases.append(("正例-SDK 使用仓库内相对路径", pv.sdk_apk_path(ROOT / "app/build/candidate.apk") == Path("app/build/candidate.apk"), []))
    rejected_outside = False
    try:
        pv.sdk_apk_path(ROOT.parent / "outside.apk")
    except ValueError:
        rejected_outside = True
    cases.append(("反例-SDK 拒绝仓库外 APK 路径", rejected_outside, []))

    failed = [name for name, ok, _ in cases if not ok]
    for name, ok, problems in cases:
        print(f"[{'PASS' if ok else 'FAIL'}] {name}" + ("" if ok else f" -> {problems}"))
    print(f"cases={len(cases)} passed={len(cases) - len(failed)} failed={len(failed)}")
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main())
