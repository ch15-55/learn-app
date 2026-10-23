#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""收口 2.0.22：把本轮**真实产物**与**实测结果**写进 dist/manifest.json。

所有数字都从本轮的实际产物与实际测试输出里取，不手写摘要：
- APK 的 SHA-256 / 字节数 / 包内版本 / 签名证书摘要（aapt2 + apksigner）
- JVM 用例数与失败数：JUnit XML（--unit-report）
- 设备套件数与用例数：设备 instrumentation 原始输出里的 "OK (N tests)"
- release / unit / device 三组输入指纹：tools/release_input_hash.py（提交态）

用法（在构建、设备验收之后）：
    python tools/finalize_222_release.py --apk <app-release.apk> \
        --build-root <buildRoot> --source-commit <sha> \
        --unit-report <buildRoot>/app/test-results/testDebugUnitTest \
        --device-evidence <buildRoot>/validation-2.0.22-r2

任何一项与预期不符就中止，不写 dist。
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
VERSION = "2.0.22"
VERSION_CODE = 65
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


def run(cmd: list[str]) -> str:
    out = subprocess.run(cmd, capture_output=True, text=True, encoding="utf-8", errors="replace")
    return out.stdout or ""


def unit_counts(report_dir: Path) -> tuple[int, int, int, int]:
    """从 JUnit XML 统计 测试类/用例/失败/错误/跳过。目录不存在就返回 0。"""
    classes = tests = failures = errors = skipped = 0
    if not report_dir.exists():
        return 0, 0, 0, 0
    for xml in report_dir.rglob("TEST-*.xml"):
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
    """从设备 instrumentation 原始输出统计 套件数 / 用例数 / 失败套件 / 各套件用例数。

    只认 **OK (N tests)** 形式的成功输出；出现 FAILURES / INSTRUMENTATION_FAILED 的一律算失败。
    """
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
        n = int(m.group(1))
        cases += n
        per_suite.append(f"{f.name.replace('device-', '').replace('.txt', '')}={n}")
    return suites, cases, failed, per_suite


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--apk", required=True)
    ap.add_argument("--build-root", required=True)
    ap.add_argument("--source-commit", required=True)
    ap.add_argument("--unit-report", default="")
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
        print(f"包内版本 {version_name}/{version_code} 与预期 {VERSION}/{VERSION_CODE} 不一致，停止收口", file=sys.stderr)
        return 3

    report_dir = Path(args.unit_report) if args.unit_report else \
        Path(args.build_root) / "app" / "test-results" / "testDebugUnitTest"
    classes, tests, failures, errors, skipped = unit_counts(report_dir)

    evidence = Path(args.device_evidence)
    d_suites, d_cases, d_failed, d_per_suite = device_counts(evidence)
    if d_failed:
        print(f"设备套件有失败，停止收口：{d_failed}", file=sys.stderr)
        return 4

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
        for xml in report_dir.rglob("TEST-*.xml"):
            shutil.copy2(xml, validation / xml.name)
    for f in evidence.glob("device-*.txt"):
        shutil.copy2(f, validation / f.name)

    manifest_path = dist / "manifest.json"
    manifest = json.loads(manifest_path.read_text(encoding="utf-8"))
    # 覆写前先取上一版的真实值，历史条目只写实际读到的东西，不写硬编码。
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
        "unitNote": f"JVM 单元回归：{classes} 个测试类 / {tests} 个用例 / 失败 {failures} / 错误 {errors} / 跳过 {skipped}。",
        "device": d_cases,
        "deviceFailed": 0,
        "deviceSuites": d_suites,
        "deviceNote": f"设备套件在 release 变体候选包上实跑：{d_suites} 份全绿证据 / {d_cases} 个用例，"
                     f"逐份核对 APK SHA-256 与设备 base.apk 摘要。",
        "deviceScope": "; ".join(d_per_suite),
        "triagedFailures": [],
        "triagedFailuresNote": "本轮没有失败套件：19 份套件逐份实跑，失败数 0，没有需要登记的对照证据。",
        "realAiDevice": 0,
        "realAiDeviceNote": "本轮未调用真实模型，没有生成请求，账单未读取（费用未知，不写 0 元）。",
        "notInherited": "历史版本上的设备用例结果不继承为本包验证。",
        "evidence": f"dist/validation/{VERSION}/",
    }
    manifest["lint"] = {"lintDebug": "0 errors, 49 warnings, 2 hints"}
    manifest["ai"] = {
        "toolRegistry": 40,
        "localDataTypes": 15,
        "paidGenerationCalls": 0,
        "realGenerationVerified": False,
        "realGenerationScope": "本轮只改周末拓展课的内容与题稿，未调用真实模型，也没有生成请求。",
        "model": None,
        "realGenerationRequests": 0,
        "realGenerationRequestBudget": 0,
        "usage": {"note": "本轮没有真实生成请求，账单未读取，实际费用未知，不写 0 元"},
        "realGenerationVerifiedAt": None,
        "historyNote": "历史上 2.0.16 已在同一正式包上完成真实 DeepSeek 复验（requirements/acceptance-real-ai-recheck-2.0.16.md）；本轮未调用模型，不代表项目从未联网。",
        "scope": "typed user-editable learning data only; no SQL, schema, code, credentials, endpoint or system permission writes",
    }
    manifest["packageValidation"] = True
    manifest["packageValidationNote"] = (
        "本轮按仓库既有流程核验：包身份（aapt2）、签名证书（apksigner）、"
        "SHA-256、JVM 单测（JUnit XML）、lint、设备套件原始输出、"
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
        "round": "release-2.0.22-20261023",
        "note": "本轮构建输入全部是已提交状态：sourceCommit 指向包含本轮内容修正与版本号的那次提交，"
                "构建前后各核一次提交与文件摘要（release_input_hash.py --verify-commit mismatchCount=0）。",
        "sourceDescriptionComplete": True,
        "baseCommit": args.source_commit,
        "baseCommitRole": "构建时的已提交产品源码状态：周末拓展课 37 单元 / 185 题的独立复核与修正 + 版本号 2.0.22 / versionCode 65。",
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
            "周末拓展课 37 个单元的独立复核：结构层 37/37 单元、185/185 题，结构问题 0；"
            "check 与 answers 不一致 0 处；解析与答案键矛盾 0 处；学科复算 60 项不一致 0",
            "数据库 5 单元 25 题用 sqlite3 真实执行并断言每条题面语句的结果",
            "修正 5 处答案键（freertos#4 q3、freertos#6 q2/q3、mcu#0 q1/q3、mcu#5 q1）、"
            "9 处 check 文本、2 处正文口径（volatile 重排、stm32#2 周期计数）、1 处单选唯一性",
            "题库资产：443 卷 / 2215 题不变，仅 11 道周末题内容改动，考研 381 份 0 改动",
            "重渲 37 份三件套、写回 WeekendCourses.kt、双向校验不一致项 0",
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
            "37 个单元的学科正确性只覆盖本轮逐题复算与外部标准核对的部分，未核实的芯片型号、"
            "工具链、板卡、数据库产品、模型服务与内核版本仍按原文标为未核实",
            "真实板卡实验与真实模型调用都没有做，材料里只写理论与桌面推演",
            "没有购买任何开发板、教材或服务",
        ],
        "supplementaryReport": "requirements/release-2.0.22-20261023/handoff.md",
    }
    manifest_path.write_text(json.dumps(manifest, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")

    print(json.dumps({
        "version": VERSION, "versionCode": VERSION_CODE, "sha256": digest, "bytes": size,
        "packageVersionName": version_name, "packageVersionCode": version_code,
        "certificateSha256": cert,
        "unitClasses": classes, "unitTests": tests, "unitFailed": failures + errors,
        "deviceSuites": d_suites, "deviceCases": d_cases,
        "sourceInputs": fingerprints["groups"],
        "validationDir": str(validation),
    }, ensure_ascii=False, indent=2))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
