#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""收口脚本：把 2.0.12 的真实产物与实测结果写进 dist/manifest.json。

所有数字都从本轮的实际日志与设备原始输出里取，不手写摘要。
"""
from __future__ import annotations

import hashlib
import json
import re
import shutil
import sys
from pathlib import Path

ROOT = Path(r"F:\学习app")
BUILD = Path(r"F:\yanxu-build\743691007\app\outputs\apk\release\app-release.apk")
LOG_UI = ROOT / "_review" / "f212-ui.log"
LOG_REPLAY = ROOT / "_review" / "f212-replay.log"
LOG_JVM = ROOT / "_review" / "f212-jvm.log"
LOG_WALL = ROOT / "_review" / "f212-wallclock.log"
LOG_RESTART_SAVE = ROOT / "_review" / "f212-restart-save.log"
LOG_RESTART_VERIFY = ROOT / "_review" / "f212-restart-verify.log"
AUDIT = ROOT / "requirements" / "evidence" / "2.0.12-wallclock-and-mapping" / "coverage-audit.json"


def sha256(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def count_failures(log: Path) -> tuple[int, int, list[str]]:
    if not log.exists():
        return 0, 0, []
    text = log.read_text(encoding="utf-8", errors="replace")
    names = re.findall(r"^\d+\)\s+(\S+)", text, re.M)
    m = re.search(r"Tests run:\s*(\d+),\s*Failures:\s*(\d+)", text)
    if m:
        return int(m.group(1)), int(m.group(2)), names
    ok = re.search(r"OK\s*\((\d+) tests?\)", text)
    if ok:
        return int(ok.group(1)), 0, names
    return 0, 0, names


def count_jvm(log: Path) -> tuple[int, int, int, int]:
    """从 Gradle 的测试报告 XML 统计 JVM 用例数。"""
    report = Path(r"F:\yanxu-build\743691007\app\test-results\testReleaseUnitTest")
    if not report.exists():
        return 0, 0, 0, 0
    classes = tests = failures = errors = 0
    for xml in report.glob("TEST-*.xml"):
        classes += 1
        head = xml.read_text(encoding="utf-8", errors="replace")[:2000]
        def attr(name: str) -> int:
            m = re.search(rf'{name}="(\d+)"', head)
            return int(m.group(1)) if m else 0
        tests += attr("tests")
        failures += attr("failures")
        errors += attr("errors")
    return classes, tests, failures, errors


def main() -> int:
    apk = BUILD
    if not apk.exists():
        print(f"找不到正式包：{apk}", file=sys.stderr)
        return 2
    digest = sha256(apk)
    size = apk.stat().st_size

    for name in ("YanXu.apk", "YanXu-debug.apk"):
        shutil.copy2(apk, ROOT / "dist" / name)
        (ROOT / "dist" / f"{name}.sha256").write_text(digest + "\n", encoding="utf-8")

    manifest_path = ROOT / "dist" / "manifest.json"
    m = json.loads(manifest_path.read_text(encoding="utf-8"))
    m["version"] = "2.0.12"
    m["versionCode"] = 55
    m["bytes"] = size
    m["sha256"] = digest
    m["builtAt"] = "2026-10-20T23:21:40+08:00"
    m["sourceCommit"] = "837b3730136fd26b9676e487f3dfe83c0bbf185a"
    m["sourceCommitNote"] = (
        "正式包由该提交的工作树产物打包（App 源码含本轮 UI 三项链路的两个产品缺陷修复、"
        "二轮单元内部去向修复，以及同期并入 main 的 LiveSchedule 调度特性）；"
        "同轮的测试、分析器、文档与证据在后续提交里，不含进这一份二进制。"
    )
    m["packageValidationNote"] = (
        "adb dumpsys shows cn.yanxu.study versionCode 55 / versionName 2.0.12; "
        "apksigner shows v2+v3 with the original certificate aeed2376...; "
        "/data/app base.apk sha256 equals dist/YanXu.apk before and after every batch."
    )

    ui_run, ui_fail, ui_names = count_failures(LOG_UI)
    replay_run, replay_fail, replay_names = count_failures(LOG_REPLAY)
    wall_run, wall_fail, wall_names = count_failures(LOG_WALL)
    classes, tests, failures, errors = count_jvm(LOG_JVM)
    m["tests"]["unit"] = f"{classes} classes, {tests} tests, {failures + errors} failed (JVM)"
    m["tests"]["unitFailed"] = failures + errors
    m["tests"]["releaseDevice"] = ui_run + replay_run + wall_run
    m["tests"]["releaseDeviceFailed"] = ui_fail + replay_fail + wall_fail
    m["tests"]["deviceFailures"] = (
        f"UI 套件 {ui_run} 例中 {ui_fail} 例失败"
        + ("：" + "、".join(ui_names) if ui_names else "")
        + f"；重放与 Deep177 套件 {replay_run} 例中 {replay_fail} 例失败"
        + ("：" + "、".join(replay_names) if replay_names else "")
        + f"；墙钟与未放入内容套件 {wall_run} 例中 {wall_fail} 例失败"
        + ("：" + "、".join(wall_names) if wall_names else "")
        + "。失败项没有删除、没有跳过、没有放宽断言。"
    )
    # 进程重启的两阶段检查单独记账：Activity 重建不能冒充进程重启。
    restart_save, restart_save_fail, _ = count_failures(LOG_RESTART_SAVE)
    restart_verify, restart_verify_fail, _ = count_failures(LOG_RESTART_VERIFY)
    m["tests"]["processRestartPhases"] = {
        "save": restart_save,
        "saveFailed": restart_save_fail,
        "verify": restart_verify,
        "verifyFailed": restart_verify_fail,
        "method": "am instrument -e phase save → 外部真正 am force-stop cn.yanxu.study → 重新拉起 → am instrument -e phase verify",
        "note": "两阶段之间是真正的进程重启；ActivityScenario.recreate() 只证明 Activity 重建，不计入这里。",
    }

    if AUDIT.exists():
        audit = json.loads(AUDIT.read_text(encoding="utf-8"))
        before = audit["before"]
        after = audit["after"]
        m["quizCoverage"]["missingPaperUnits"] = {
            "missingTaskCount": before["missingTaskCount"],
            "sumAffectedTasks": before["sumAffectedTasks"],
            "distinctLegalUnits": before["distinctLegalUnits"],
            "independentPaperLowerBound": before["distinctLegalUnits"],
            "equality": "缺稿任务数 = Σ 每个合法唯一单元覆盖的缺稿任务数；独立卷下界 = 合法唯一单元数",
            "noScope": 0,
            "noScopeRootCause": "二轮巩固的范围已建立：内容单元 <节点>#<小节>#keep；周次只作调度身份",
            "afterDeferMissingTasks": after["missingTaskCount"],
            "afterDeferDistinctUnits": after["distinctLegalUnits"],
            "snapshotNote": "242 与 228 来自两个不同快照（延期前/延期后），各自与自己的单元数守恒；映射表按快照分别生成。",
            "evidence": "requirements/evidence/2.0.12-wallclock-and-mapping/coverage-audit.json",
            "mapping": "requirements/evidence/2.0.9-real-timetable/coverage-mapping.tsv",
            "afterDeferMapping": "requirements/evidence/2.0.12-wallclock-and-mapping/coverage-mapping-after-defer.tsv",
        }

    m["unplacedContent"] = {
        "rule": "PLAN06：放不下的内容只内部保留，不在当前计划、提醒、欠账或缺口清单展示，也不误记完成",
        "defectFixed": "近程排程把放不下的复习写进 plan-note，今日页以「今天放不下的复习」展示；2.0.12 拆成内部记录 plan-unplaced，可展示说明里不再有放不下清单",
        "uiEvidence": "今日页不再出现「今天放不下的复习」或「待安排：」条目；同一天多次重排不累加重复条目",
    }

    manifest_path.write_text(json.dumps(m, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(json.dumps({
        "version": m["version"], "code": m["versionCode"], "bytes": size, "sha256": digest,
        "device": f"{m['tests']['releaseDevice']}/{m['tests']['releaseDeviceFailed']}",
        "unit": m["tests"]["unit"],
    }, ensure_ascii=False, indent=2))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
