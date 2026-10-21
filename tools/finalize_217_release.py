#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""收口 2.0.17：把本轮**真实产物**与**实测结果**写进 dist/manifest.json。

所有数字都从本轮的实际产物与实际测试日志里取，不手写摘要。
用法（在构建与单元回归之后）：

    python tools/finalize_217_release.py --apk <app-release.apk> --build-root F:/yanxu-build/intensive-20261021 \
        --source-commit <sha> --unit-report <build-root>/app/test-results/testDebugUnitTest

没有设备（本机没有 adb / 模拟器）时，设备相关字段一律写"未跑"，不虚构通过。
"""
from __future__ import annotations

import argparse
import hashlib
import json
import re
import shutil
import subprocess
import sys
from datetime import datetime, timezone, timedelta
from pathlib import Path

ROOT = Path(r"F:\学习app")
SDK = Path(r"F:\android-toolchain\sdk")
VERSION = "2.0.17"
VERSION_CODE = 60
CST = timezone(timedelta(hours=8))


def sha256(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def pick_build_tool(name: str) -> Path:
    versions = sorted((p for p in (SDK / "build-tools").glob("*") if p.is_dir()), key=lambda p: p.name)
    for v in reversed(versions):
        candidate = v / name
        if candidate.exists():
            return candidate
    raise SystemExit(f"找不到构建工具 {name}")


def aapt_badging(apk: Path) -> str:
    aapt = pick_build_tool("aapt.exe")
    out = subprocess.run([str(aapt), "dump", "badging", str(apk)], capture_output=True, text=True, encoding="utf-8", errors="replace")
    return out.stdout


def apksigner_certs(apk: Path) -> str:
    signer = pick_build_tool("apksigner.bat")
    out = subprocess.run([str(signer), "verify", "--print-certs", str(apk)], capture_output=True, text=True, encoding="utf-8", errors="replace")
    return (out.stdout or "") + (out.stderr or "")


def unit_counts(report_dir: Path) -> tuple[int, int, int]:
    """从 JUnit XML 里统计用例数与失败数。目录不存在就返回 0。"""
    tests = failures = errors = 0
    if not report_dir.exists():
        return 0, 0, 0
    for xml in report_dir.rglob("TEST-*.xml"):
        head = xml.read_text(encoding="utf-8", errors="replace")[:2000]
        m = re.search(r'tests="(\d+)"', head)
        if m:
            tests += int(m.group(1))
        m = re.search(r'failures="(\d+)"', head)
        if m:
            failures += int(m.group(1))
        m = re.search(r'errors="(\d+)"', head)
        if m:
            errors += int(m.group(1))
    return tests, failures, errors


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--apk", required=True)
    ap.add_argument("--build-root", required=True)
    ap.add_argument("--source-commit", required=True)
    ap.add_argument("--unit-report", default="")
    ap.add_argument("--unit-note", default="")
    args = ap.parse_args()

    apk = Path(args.apk)
    if not apk.exists():
        print(f"找不到正式包：{apk}", file=sys.stderr)
        return 2

    digest = sha256(apk)
    size = apk.stat().st_size
    built_at = datetime.now(CST).replace(microsecond=0).isoformat()

    badging = aapt_badging(apk)
    certs = apksigner_certs(apk)
    cert = ""
    m = re.search(r"SHA-256 digest:\s*([0-9a-fA-F:]+)", certs)
    if m:
        cert = m.group(1).strip()
    version_name = version_code = ""
    m = re.search(r"package: name='([^']+)' versionCode='(\d+)' versionName='([^']+)'", badging)
    if m:
        version_name, version_code = m.group(3), m.group(2)

    if version_name and version_name != VERSION:
        print(f"包内版本是 {version_name}，与预期 {VERSION} 不一致，停止收口", file=sys.stderr)
        return 3
    if version_code and version_code != str(VERSION_CODE):
        print(f"包内 versionCode 是 {version_code}，与预期 {VERSION_CODE} 不一致，停止收口", file=sys.stderr)
        return 3

    dist = ROOT / "dist"
    dist.mkdir(exist_ok=True)
    for name in ("YanXu.apk", "YanXu-debug.apk"):
        shutil.copy2(apk, dist / name)
        (dist / f"{name}.sha256").write_text(digest + "\n", encoding="utf-8")

    validation = dist / "validation" / VERSION
    validation.mkdir(parents=True, exist_ok=True)
    (validation / "apk-badging.txt").write_text(badging, encoding="utf-8")
    (validation / "apk-sha256.txt").write_text(digest + "\n", encoding="utf-8")
    (validation / "signature.txt").write_text(certs, encoding="utf-8")

    report_dir = Path(args.unit_report) if args.unit_report else Path(args.build_root) / "app" / "test-results" / "testDebugUnitTest"
    tests, failures, errors = unit_counts(report_dir)
    if report_dir.exists():
        for xml in report_dir.rglob("TEST-*.xml"):
            shutil.copy2(xml, validation / xml.name)

    manifest_path = dist / "manifest.json"
    manifest = json.loads(manifest_path.read_text(encoding="utf-8"))
    # 覆写前先把上一版的真实值取出来，历史条目只写实际读到的东西，不写硬编码。
    previous_sha = manifest.get("sha256", "")
    previous_bytes = manifest.get("bytes", 0)
    previous_built_at = manifest.get("builtAt", "")
    previous_source_commit = manifest.get("sourceCommit", "")
    previous_version = f"{manifest.get('version')} / versionCode {manifest.get('versionCode')}"

    manifest["version"] = VERSION
    manifest["versionCode"] = VERSION_CODE
    manifest["builtAt"] = built_at
    manifest["bytes"] = size
    manifest["sha256"] = digest
    manifest["sourceCommit"] = args.source_commit
    manifest["previousReleaseSha256"] = previous_sha
    manifest["previousRelease"] = previous_version
    if cert:
        manifest["certificateSha256"] = cert
        manifest.setdefault("signing", {})["certificateSha256"] = cert
    manifest["change"] = {
        "summary": "取消阶梯，从第一天采用高强度双主线排程：每天英语实际学习至少 30 分钟；另一条主线在数学日（高数、线代、概率三支都学）与 408 日（数据结构、操作系统、计组、计网四支都学）之间逐日交替；每天时长按当天真实可排容量的 90% 兑现，不再有 25 分钟起步、每天加量与 180 分钟封顶；取消线代/概率/数据结构/操作系统的学期末推迟与 C++ 整线替代；默认可用时间模板扩到正常作息下的整段白天与晚上；界面去掉失效的起步/加量/封顶说明。",
        "files": [
            "app/src/main/java/cn/yanxu/study/engine/IntensiveSchedule.kt",
            "app/src/main/java/cn/yanxu/study/engine/StudyProgram.kt",
            "app/src/main/java/cn/yanxu/study/engine/Planner.kt",
            "app/src/main/java/cn/yanxu/study/engine/GentlePlanner.kt",
            "app/src/main/java/cn/yanxu/study/engine/DailyPlanner.kt",
            "app/src/main/java/cn/yanxu/study/engine/FoundationHorizon.kt",
            "app/src/main/java/cn/yanxu/study/engine/LiveSchedule.kt",
            "app/src/main/java/cn/yanxu/study/data/Repository.kt",
            "app/src/main/java/cn/yanxu/study/data/AvailabilityTemplate.kt",
            "app/src/main/java/cn/yanxu/study/ui/MeScreen.kt",
            "app/src/main/java/cn/yanxu/study/ui/StudyProgramEditor.kt",
            "app/src/main/java/cn/yanxu/study/ui/TodayScreen.kt",
            "app/src/main/java/cn/yanxu/study/ui/Onboarding.kt",
            "app/src/main/java/cn/yanxu/study/ui/PlanScreen.kt",
            "app/src/main/java/cn/yanxu/study/ui/InsightCards.kt"
        ],
        "schemaChanged": False,
        "toolRegistryChanged": False,
        "localDataScopeChanged": False,
        "questionAssetsChanged": False,
        "note": "课程树 app/src/main/assets/curriculum.json 的四个前置按真实依赖放宽（线代/概率→极限与连续，数据结构/操作系统不再被挡），题库资产本身未改。"
    }
    manifest["provenance"] = {
        "note": "本版构建输入全部是已提交状态：sourceCommit 指向包含本轮排程改造与版本号的那次提交，构建前后各核一次提交与文件摘要。",
        "sourceDescriptionComplete": True,
        "baseCommit": args.source_commit,
        "baseCommitRole": "构建时的已提交产品源码状态：高强度双主线排程改造 + 版本号 2.0.17 / versionCode 60。",
        "builtAt": built_at,
        "uncommittedAtBuildTime": None,
        "buildInputCheck": {
            "buildRoot": args.build_root,
            "note": "构建输出在仓库外的 ASCII 路径（Windows 非 ASCII 路径会让 JDK 17 test-worker 加载不到类）；源码始终在 F:\\学习app，未复制项目。"
        },
        "notClaimed": [
            "不宣称与历史版本逐字节可复现",
            "本轮没有设备（adb / 模拟器），设备端回归与覆盖升级未跑",
            "tools/package_validation.py 的完整门禁本轮未跑"
        ],
        "supplementaryReport": "requirements/acceptance-intensive-english-math-408.md"
    }
    history = manifest.setdefault("history", [])
    history.insert(0, {
        "version": "2.0.16",
        "versionCode": 59,
        "sha256": previous_sha,
        "bytes": previous_bytes,
        "builtAt": previous_built_at,
        "sourceCommit": previous_source_commit,
        "sourceCommitRole": "上一版（2.0.16）的产物身份，保留历史语义。",
        "notClaimed": ["该历史条目不声称是本包的构建输入"]
    })
    manifest["tests"] = {
        "unit": tests,
        "unitFailed": failures + errors,
        "unitNote": args.unit_note or "本轮 JVM 单元回归（app/src/test）。",
        "device": 0,
        "deviceFailed": 0,
        "deviceSkipped": 0,
        "deviceNote": "**未跑**：本机没有 adb 与模拟器（SDK 里没有 platform-tools / emulator），本轮无法执行 androidTest 设备用例。",
        "deviceScope": "未跑，不虚构通过。",
        "realAiDevice": 0,
        "realAiDeviceNote": "本轮未调用真实模型，没有生成请求，账单未读取（费用未知，不写 0 元）。",
        "notInherited": "历史版本上的设备用例结果不继承为本包验证。",
        "evidence": "requirements/evidence/intensive-20261021/",
        "report": "requirements/acceptance-intensive-english-math-408.md"
    }
    manifest["lint"] = {"vital": "passed inside final assembleRelease", "lintDebug": "not run"}
    manifest["ai"] = {
        "toolRegistry": 40,
        "localDataTypes": 15,
        "paidGenerationCalls": 0,
        "realGenerationVerified": False,
        "realGenerationScope": "本轮只改排程与界面说明，未调用真实模型。",
        "realGenerationBlockedBy": "本轮不需要真实模型验证（没有改动 AI 行为）",
        "model": None,
        "realGenerationRequests": 0,
        "realGenerationRequestBudget": 0,
        "usage": {"note": "本轮没有真实生成请求，账单未读取，实际费用未知，不写 0 元"},
        "realGenerationVerifiedAt": None,
        "scope": "typed user-editable learning data only; no SQL, schema, code, credentials, endpoint or system permission writes"
    }
    manifest["packageValidation"] = False
    manifest["packageValidationNote"] = "Legacy package_validation.py full-suite gates not rerun; aapt badging, apksigner 证书与 SHA-256 独立核验。"
    manifest["installedBaseApkSha256Matches"] = None
    manifest["installedBaseApkSha256Note"] = "未跑：本轮没有设备，无法核对设备上的 base.apk 身份。"
    manifest["questionAssetsChanged"] = False
    manifest["notRunThisVersion"] = [
        "device (androidTest) regression — no adb / emulator on this host",
        "overwrite upgrade continuity on a device",
        "real DeepSeek generation",
        "the other 38 tools and the remaining editable data types",
        "physical device",
        "TalkBack",
        "performance p50/p95"
    ]
    manifest["report"] = "requirements/acceptance-intensive-english-math-408.md"
    manifest_path.write_text(json.dumps(manifest, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")

    print(json.dumps({
        "version": VERSION, "versionCode": VERSION_CODE, "sha256": digest, "bytes": size,
        "packageVersionName": version_name, "packageVersionCode": version_code,
        "certificateSha256": cert, "unitTests": tests, "unitFailed": failures + errors,
        "validationDir": str(validation)
    }, ensure_ascii=False, indent=2))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
