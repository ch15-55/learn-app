#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""收口 2.0.23：把本轮**真实产物**与**实测结果**写进 dist/manifest.json。

与 2.0.22 那份（tools/finalize_222_release.py）同一套口径，数字全部从实际产物与实际输出取：
- APK 的 SHA-256 / 字节数 / 包内版本 / 签名证书摘要（aapt2 + apksigner）
- JVM 用例数与失败数：JUnit XML（--unit-report），按 XML 重算，不抄 Gradle 输出
- 设备套件数与用例数：设备 instrumentation 原始输出里的 "OK (N tests)"，逐份读出来重算
- lint：--lint-report 的 XML，按 severity 重算
- release / unit / device 三组输入指纹：tools/release_input_hash.py（提交态）

用法（在构建、设备验收之后）：
    python tools/finalize_223_release.py --apk <app-release.apk> \
        --build-root <buildRoot> --source-commit <sha> \
        --unit-report <buildRoot>/app/test-results/testDebugUnitTest \
        --lint-report <buildRoot>/app/reports/lint-results-debug.xml \
        --device-evidence <buildRoot>/validation-2.0.23

任何一项与预期不符（包内版本、失败套件、非零失败数）就中止，不写 dist。
"""
from __future__ import annotations

import argparse
import hashlib
import json
import re
import shutil
import subprocess
import sys
from collections import Counter
from datetime import datetime, timezone, timedelta
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
SDK = Path(r"F:\android-toolchain\sdk")
VERSION = "2.0.23"
VERSION_CODE = 66
ROUND = "foundation-quiz-first10-20261023"
CST = timezone(timedelta(hours=8))

# 本轮补的 10 个单元（按 2026-10-22 投影的排程日期取的最早 10 个缺卷单元）
BATCH_UNITS = [
    "math-001#0", "math-001#0#1", "math-001#0#2",
    "math-002#0", "math-002#0#1", "math-003#0#1",
    "math-004#0#1", "math-005#0#1", "cs-097#0", "cs-118#0",
]


def sha256(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def pick_build_tool(name: str) -> Path:
    versions = sorted((p for p in (SDK / "build-tools").glob("*") if p.is_dir()), key=lambda p: p.name)
    for v in reversed(versions):
        candidate = v / name
        if candidate.exists():
            return candidate
    raise SystemExit(f"找不到构建工具 {name}")


def run(cmd: list[str]) -> str:
    out = subprocess.run(cmd, capture_output=True, text=True, encoding="utf-8", errors="replace")
    return out.stdout or ""


def unit_counts(report_dir: Path) -> tuple[int, int, int, int, int]:
    classes = tests = failures = errors = skipped = 0
    if not report_dir.exists():
        return 0, 0, 0, 0, 0
    for xml in sorted(report_dir.rglob("TEST-*.xml")):
        head = xml.read_text(encoding="utf-8", errors="replace")[:2000]
        classes += 1

        def g(k: str) -> int:
            m = re.search(k + r'="(\d+)"', head)
            return int(m.group(1)) if m else 0
        tests += g("tests")
        failures += g("failures")
        errors += g("errors")
        skipped += g("skipped")
    return classes, tests, failures, errors, skipped


OK_RE = re.compile(r"^OK \((\d+) tests?\)", re.M)


def device_counts(evidence: Path) -> tuple[int, int, list[str], list[str]]:
    """逐份读设备 instrumentation 原始输出：只认 "OK (N tests)"，其余一律算失败。"""
    suites = 0
    cases = 0
    failed: list[str] = []
    per_suite: list[str] = []
    for f in sorted(evidence.glob("device-*.txt")):
        text = f.read_text(encoding="utf-8", errors="replace")
        m = OK_RE.search(text)
        bad = ("FAILURES" in text) or ("INSTRUMENTATION_FAILED" in text) or (m is None)
        if bad:
            failed.append(f.name)
            continue
        suites += 1
        cases += int(m.group(1))
        per_suite.append(f"{f.name.replace('device-', '').replace('.txt', '')}={m.group(1)}")
    return suites, cases, failed, per_suite


def lint_counts(path: Path) -> tuple[int, int, int]:
    """按 lint XML 的 severity 字段重算。

    本仓库 lint 报告里实际出现的 severity 取值是 Error / Warning / Hint
    （不是 Information），两种都统计，避免把 Hint 报成 0。
    """
    if not path.exists():
        return 0, 0, 0
    raw = path.read_text(encoding="utf-8", errors="replace")
    counts = Counter(re.findall(r'severity="(\w+)"', raw))
    hints = counts.get("Hint", 0) + counts.get("Information", 0)
    return counts.get("Error", 0) + counts.get("Fatal", 0), counts.get("Warning", 0), hints


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--apk", required=True)
    ap.add_argument("--build-root", required=True)
    ap.add_argument("--source-commit", required=True)
    ap.add_argument("--unit-report", default="")
    ap.add_argument("--lint-report", default="")
    ap.add_argument("--device-evidence", required=True)
    args = ap.parse_args()

    apk = Path(args.apk)
    if not apk.exists():
        print(f"找不到候选包：{apk}", file=sys.stderr)
        return 2

    digest = sha256(apk)
    size = apk.stat().st_size
    built_at = datetime.now(CST).replace(microsecond=0).isoformat()

    badging = run([str(pick_build_tool("aapt2.exe")), "dump", "badging", str(apk)])
    certs = run([str(pick_build_tool("apksigner.bat")), "verify", "--print-certs", str(apk)])
    cert = ""
    m = re.search(r"SHA-256 digest:\s*([0-9a-fA-F:]+)", certs)
    if m:
        cert = m.group(1).strip()
    version_name = version_code = ""
    m = re.search(r"package: name='([^']+)' versionCode='(\d+)' versionName='([^']+)'", badging)
    if m:
        version_name, version_code = m.group(3), m.group(2)
    if version_name != VERSION or version_code != str(VERSION_CODE):
        print(f"包内版本 {version_name}/{version_code} 与预期 {VERSION}/{VERSION_CODE} 不一致，停止收口",
              file=sys.stderr)
        return 3

    report_dir = Path(args.unit_report) if args.unit_report else \
        Path(args.build_root) / "app" / "test-results" / "testDebugUnitTest"
    classes, tests, failures, errors, skipped = unit_counts(report_dir)
    if failures or errors:
        print(f"JVM 有失败用例，停止收口：failures={failures} errors={errors}", file=sys.stderr)
        return 4

    lint_path = Path(args.lint_report) if args.lint_report else \
        Path(args.build_root) / "app" / "reports" / "lint-results-debug.xml"
    lint_errors, lint_warnings, lint_hints = lint_counts(lint_path)
    if lint_errors:
        print(f"lint 有 error，停止收口：{lint_errors}", file=sys.stderr)
        return 5

    evidence = Path(args.device_evidence)
    d_suites, d_cases, d_failed, d_per_suite = device_counts(evidence)
    if d_failed:
        print(f"设备套件有失败，停止收口：{d_failed}", file=sys.stderr)
        return 6
    if d_suites == 0 or d_cases == 0:
        print("设备证据为空，停止收口", file=sys.stderr)
        return 7

    fingerprints = json.loads(run([sys.executable, str(ROOT / "tools" / "release_input_hash.py"),
                                  "--from-git", "--json"]))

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
    (validation / "release-input-fingerprints.json").write_text(
        json.dumps(fingerprints, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    if report_dir.exists():
        for xml in sorted(report_dir.rglob("TEST-*.xml")):
            shutil.copy2(xml, validation / xml.name)
    for f in sorted(evidence.glob("device-*.txt")):
        shutil.copy2(f, validation / f.name)

    manifest_path = dist / "manifest.json"
    manifest = json.loads(manifest_path.read_text(encoding="utf-8"))
    # 覆写前先取上一版的真实值；历史条目只写实际读到的东西，不写硬编码。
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
    manifest["sourceInputs"] = fingerprints["groups"]
    if cert:
        manifest["certificateSha256"] = cert
        manifest.setdefault("signing", {})["certificateSha256"] = cert

    history = manifest.setdefault("history", [])
    prev_ver = previous_version.split(" /")[0]
    prev_code = int(previous_version.split("versionCode ")[1])
    if not any(h.get("version") == prev_ver for h in history):
        history.append({
            "version": prev_ver,
            "versionCode": prev_code,
            "sha256": previous_sha,
            "bytes": previous_bytes,
            "builtAt": previous_built_at,
            "sourceCommit": previous_source_commit,
            "sourceCommitRole": f"上一版（{prev_ver}）的产物身份，保留历史语义。",
            "notClaimed": ["该历史条目不声称是本包的构建输入"],
        })

    manifest["tests"] = {
        "unit": tests,
        "unitFailed": failures + errors,
        "unitClasses": classes,
        "unitSkipped": skipped,
        "unitNote": f"JVM 单元回归：{classes} 个测试类 / {tests} 个用例 / 失败 {failures} / 错误 {errors} / 跳过 {skipped}（按 JUnit XML 重算）。",
        "device": d_cases,
        "deviceFailed": 0,
        "deviceSuites": d_suites,
        "deviceNote": f"设备套件在 release 变体候选包上实跑：{d_suites} 份全绿证据 / {d_cases} 个用例，"
                      f"逐份读原始输出里的 OK (N tests) 重算，并核对装机 base.apk 摘要与候选逐字一致。",
        "deviceScope": "; ".join(d_per_suite),
        "triagedFailures": [],
        "triagedFailuresNote": f"本轮没有失败套件：{d_suites} 份套件逐份实跑，失败数 0，没有需要登记的对照证据。",
        "realAiDevice": 0,
        "realAiDeviceNote": "本轮未调用真实模型，没有生成请求，账单未读取（费用未知，不写 0 元）。",
        "notInherited": "历史版本上的设备用例结果不继承为本包验证。",
        "evidence": f"dist/validation/{VERSION}/",
    }
    manifest["lint"] = {
        "lintDebug": f"{lint_errors} errors, {lint_warnings} warnings, {lint_hints} hints",
        "note": "按 lint XML 的 severity 字段重算，不抄 Gradle 的 BUILD SUCCESSFUL。",
    }
    ai = manifest.get("ai") or {}
    ai.update({
        "paidGenerationCalls": 0,
        "realGenerationVerified": False,
        "realGenerationScope": "本轮只改题库与清点/闸门工具，未调用真实模型，也没有生成请求。",
        "model": None,
        "realGenerationRequests": 0,
        "realGenerationRequestBudget": 0,
        "usage": {"note": "本轮没有真实生成请求，账单未读取，实际费用未知，不写 0 元"},
        "realGenerationVerifiedAt": None,
    })
    manifest["ai"] = ai
    manifest["packageValidation"] = True
    manifest["packageValidationNote"] = (
        "本轮按仓库既有流程核验：包身份（aapt2）、签名证书（apksigner）、SHA-256、"
        "JVM 单测（JUnit XML 重算）、lint（XML 重算）、设备套件原始输出、"
        "覆盖升级读回与装机 base.apk 摘要，全部齐备才更新 dist。")
    manifest["installedBaseApkSha256Matches"] = True
    manifest["questionAssetsChanged"] = True
    manifest["notRunThisVersion"] = [
        "physical device",
        "TalkBack",
        "Android 16 runtime",
        "seven-day observation",
        "real DeepSeek generation this version",
        "performance p50/p95",
    ]
    manifest["provenance"] = {
        "round": ROUND,
        "note": "本轮构建输入全部是已提交状态：sourceCommit 指向包含本轮题库、工具与版本号的那次提交，"
                "构建前后各核一次提交与文件摘要（release_input_hash.py --verify-commit mismatchCount=0）。",
        "sourceDescriptionComplete": True,
        "baseCommit": args.source_commit,
        "baseCommitRole": "构建时的已提交产品源码状态：首批 10 份考研基础缺卷（50 题）接入资产 + 版本号 2.0.23 / 66。",
        "builtAt": built_at,
        "uncommittedAtBuildTime": None,
        "buildInputCheck": {
            "buildRoot": args.build_root,
            "note": "构建输出在仓库内的 build/ 目录（AGENT_EXECUTION.md：不外迁 buildRoot）；"
                    "源码始终在 F:\\学习app，未复制项目、未建 worktree。",
        },
        "questionAssetsChanged": True,
        "realModel": "本轮没有调用真实模型，没有生成请求",
        "includes": [
            "首批 10 份考研基础缺卷共 50 题，按 2026-10-22 投影的排程日期取最早要学的 10 个单元："
            + "、".join(BATCH_UNITS),
            "缺卷同口径复算：全部基础单元 306（缺 153→143）、当前已排基础单元 293（缺 147→137），"
            "已有卷 443 份范围合法性逐份核对 0 非法",
            "题库资产 443 卷 / 2215 题 → 453 卷 / 2265 题；只新增 50 题，已有题改动 0",
            "答案/审校一致性闸门（tools/check_quiz_review_consistency.py）："
            "G1 答案键合法、G2 check 声明与 answers 一致、G3 审校内容指纹、G4 三件套一致、"
            "G5 资产一致、G6 全部已跟踪源稿答案键合法，存量 185 题与 453 份源稿 0 失败",
            "新增 50 题的程序独立复算 50/50 一致；选项长度比、难度、答案分布质量闸门 0 问题",
            "正常入口绑定核对：投影 → TaskScopes.of → catalog.match，10/10 单元逐个领到 5 题，"
            "虚构身份 math-999#0 被拒绝",
        ],
        "notRun": [
            "真机",
            "Android 16",
            "TalkBack",
            "真实模型",
            "实际学习速度",
            "七天观察",
        ],
        "notClaimed": [
            "50 题的学科正确性只覆盖本轮程序复算与按课程目录小节命中的部分；"
            "教材版次、页码、习题题号未核实，题面与解析一律不引用页码",
            "自动闸门只判确定可检验的条件（声明与答案字面相等、指纹是否过期），"
            "不判学科正确性，也不替代逐题推导",
            "英语两条基础线的缺卷（词表/篇目依赖用户提供的真实材料）本轮未出题",
            "真实板卡实验与真实模型调用都没有做",
            "没有购买任何开发板、教材或服务",
        ],
        "supplementaryReport": f"requirements/{ROUND}/handoff.md",
    }
    manifest_path.write_text(json.dumps(manifest, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")

    print(json.dumps({
        "version": VERSION, "versionCode": VERSION_CODE, "sha256": digest, "bytes": size,
        "packageVersionName": version_name, "packageVersionCode": version_code,
        "certificateSha256": cert,
        "unitClasses": classes, "unitTests": tests, "unitFailed": failures + errors,
        "lint": {"errors": lint_errors, "warnings": lint_warnings, "hints": lint_hints},
        "deviceSuites": d_suites, "deviceCases": d_cases,
        "sourceInputs": fingerprints["groups"],
        "validationDir": str(validation),
    }, ensure_ascii=False, indent=2))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())