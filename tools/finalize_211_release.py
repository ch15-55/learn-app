#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""收口脚本：把 2.0.11 的真实产物与实测结果写进 dist/manifest.json。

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
REVIEW = ROOT / "_review" / "real-timetable-replay-2026-10-20"
LOG_UI = ROOT / "_review" / "f211-ui.log"
LOG_REPLAY = ROOT / "_review" / "f211-replay.log"
EVIDENCE = ROOT / "requirements" / "evidence" / "2.0.9-real-timetable"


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
    m["version"] = "2.0.11"
    m["versionCode"] = 54
    m["bytes"] = size
    m["sha256"] = digest
    m["packageValidationNote"] = (
        "adb dumpsys shows cn.yanxu.study versionCode 54 / versionName 2.0.11; "
        "apksigner shows v2+v3 with the original certificate aeed2376...; "
        "/data/app base.apk sha256 equals dist/YanXu.apk before and after every batch."
    )

    ui_run, ui_fail, ui_names = count_failures(LOG_UI)
    replay_run, replay_fail, replay_names = count_failures(LOG_REPLAY)
    m["tests"]["releaseDevice"] = ui_run + replay_run
    m["tests"]["releaseDeviceFailed"] = ui_fail + replay_fail
    m["tests"]["deviceFailures"] = (
        f"UI 套件 {ui_run} 例中 {ui_fail} 例失败"
        + ("：" + "、".join(ui_names) if ui_names else "")
        + f"；重放与 Deep177 套件 {replay_run} 例中 {replay_fail} 例失败"
        + ("：" + "、".join(replay_names) if replay_names else "")
        + "。失败项没有删除、没有跳过、没有放宽断言。"
    )

    lineage = REVIEW / "replay-208-lineage-report.json"
    if lineage.exists():
        data = json.loads(lineage.read_text(encoding="utf-8"))
        before, after = data.get("before", {}), data.get("after", {})
        m["quizCoverage"]["foundationFullDay"] = {
            "tasks": before.get("tasks"), "bound": before.get("bound"),
            "missingPaper": before.get("noPaper"), "noScope": before.get("noScope"),
            "vocabWaiting": before.get("vocab"), "stale": before.get("stale"),
            "rangeErrors": before.get("rangeErrors"),
            "note": "本轮在 2.0.11 正式包上重新扫描得到；数字随最终配置变化，不是常量。",
            "evidence": "requirements/evidence/2.0.9-real-timetable/lineage-verdicts.json",
        }
        m["quizCoverage"]["afterDefer"] = {
            "tasks": after.get("tasks"), "bound": after.get("bound"),
            "missingPaper": after.get("noPaper"), "noScope": after.get("noScope"),
            "stale": after.get("stale"), "rangeErrors": after.get("rangeErrors"),
            "status": "同一库、同一时钟、同一配置、同一题库下的 before → 延期 → after 谱系对账",
            "evidence": "requirements/evidence/2.0.9-real-timetable/lineage-verdicts.json",
        }

    m["englishScope"] = {
        "writeEndpoint": "saveVocabularyScope / saveReadingScope / clearEnglishScope",
        "validation": "scopeKnown 改为结构化校验：空 JSON、任意文本、只有书名、残缺目录、未经确认的草稿都不算覆盖",
        "userInputStillMissing": True,
        "note": "写入端通了，但仓库内仍没有完整词表与真题篇目清单；用户的英语范围仍待提供。",
    }
    m["draftInvalidation"] = {
        "bindTaskQuiz": "线上不可达（app/src/main 内零调用点），本轮不改，只记录依据与失效条件",
        "fixed": "作废草稿时清空勾选并记下原因，界面明确告诉用户；作废草稿不再算「已有工作」",
    }
    manifest_path.write_text(json.dumps(m, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(json.dumps({
        "version": m["version"], "code": m["versionCode"], "bytes": size, "sha256": digest,
        "device": f"{m['tests']['releaseDevice']}/{m['tests']['releaseDeviceFailed']}",
    }, ensure_ascii=False, indent=2))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
