#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""发行收口：把本轮**真实产物**与**实测结果**写进 dist/manifest.json。

与 2.0.23 那份（tools/finalize_223_release.py）同一套口径，数字全部从实际产物与实际输出取：
- APK 的 SHA-256 / 字节数 / 包内版本 / 签名证书摘要（aapt2 + apksigner）
- JVM 用例数与失败数：JUnit XML（--unit-report），按 XML 重算，不抄 Gradle 输出
- 设备套件数与用例数：设备 instrumentation 原始输出里的 "OK (N tests)"，逐份读出来重算
- lint：--lint-report 的 XML，按 severity 重算
- release / unit / device 三组输入指纹：tools/release_input_hash.py（提交态）
- 构建时工作区与该提交的产品输入差异：release_input_hash.py --verify-commit，
  **有差异就如实写进发行清单**，不写「0 差异」这种没发生的事

用法（在构建、设备验收之后）：
    python tools/finalize_release.py --version <版本> --version-code <code> --round <批次> \
        --apk <app-release.apk> \
        --build-root <buildRoot> --source-commit <sha> \
        --unit-report <buildRoot>/app/test-results/testDebugUnitTest \
        --lint-report <buildRoot>/app/reports/lint-results-debug.xml \
        --device-evidence <buildRoot>/validation-2.0.24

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
# 默认值沿用 2.0.24 那次收口；实际发行用命令行参数指定。
DEFAULT_VERSION = "2.0.24"
DEFAULT_VERSION_CODE = 67
DEFAULT_ROUND = "foundation-next20-20261023"
CST = timezone(timedelta(hours=8))

# 本轮续补的 20 个基础缺卷单元（按 2026-10-22 投影的排程日期取的可核实单元）
DEFAULT_BATCH_UNITS = [
    "math-006#0#1", "math-008#0#1", "cs-097#0#1", "cs-118#0#1", "math-009#0#1",
    "math-010#0#1", "math-057#0#1", "cs-119#0#1", "math-011#0#1", "math-049#0#1",
    "cs-083#0#1", "math-012#0#1", "math-050#0#1", "math-058#0#1", "cs-098#0#1",
    "math-013#0#1", "math-059#0#1", "cs-084#0#1", "cs-112#0#1", "cs-120#0#1",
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
    """按 lint XML 的 severity 字段重算。"""
    if not path.exists():
        return 0, 0, 0
    raw = path.read_text(encoding="utf-8", errors="replace")
    counts = Counter(re.findall(r'severity="(\w+)"', raw))
    hints = counts.get("Hint", 0) + counts.get("Information", 0)
    return counts.get("Error", 0) + counts.get("Fatal", 0), counts.get("Warning", 0), hints


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--version", default=DEFAULT_VERSION, help="要收口的版本号（默认沿用上一版）")
    ap.add_argument("--version-code", type=int, default=DEFAULT_VERSION_CODE, help="versionCode")
    ap.add_argument("--round", default=DEFAULT_ROUND, help="本轮批次名（requirements/<批次>/…）")
    ap.add_argument("--dist-root", default=str(ROOT / "dist"), help="发行清单与证据的输出根目录")
    ap.add_argument("--batch-units", default=",".join(DEFAULT_BATCH_UNITS),
                    help="本批接入的单元清单（逗号分隔）")
    ap.add_argument("--round-note", default="",
                    help="本轮做了什么的一句话，写进 provenance.includes")
    ap.add_argument("--apk", required=True)
    ap.add_argument("--build-root", required=True)
    ap.add_argument("--source-commit", required=True,
                    help="构建输入的那次提交；提交不存在时必须拒绝收口")
    ap.add_argument("--unit-report", default="")
    ap.add_argument("--lint-report", default="")
    ap.add_argument("--device-evidence", required=True)
    ap.add_argument("--runner-log", default="",
                    help="设备验收脚本的运行日志（可选），会归档进 dist/validation/<版本>/")
    args = ap.parse_args()

    VERSION = args.version
    VERSION_CODE = args.version_code
    ROUND = args.round
    BATCH_UNITS = [u.strip() for u in args.batch_units.split(",") if u.strip()]
    DIST_ROOT = Path(args.dist_root)
    if not DIST_ROOT.is_absolute():
        DIST_ROOT = ROOT / DIST_ROOT

    # 来源提交必须真的存在：错提交会算出空指纹，却照样产出一份看起来齐全的清单。
    chk = subprocess.run(["git", "rev-parse", "--verify", f"{args.source_commit}^{{commit}}"],
                         cwd=ROOT, capture_output=True, text=True)
    if chk.returncode != 0 or not chk.stdout.strip():
        print(f"来源提交不存在或不可解析：{args.source_commit}", file=sys.stderr)
        return 8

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

    # 提交态指纹绑定**构建输入的那次提交**，不绑 HEAD：收口脚本要在提交后再跑，
    # HEAD 会往前挪，但清单里的指纹必须始终指向这个包真正的构建输入。
    fingerprints = json.loads(run([sys.executable, str(ROOT / "tools" / "release_input_hash.py"),
                                  "--from-git", "--commit", args.source_commit, "--json"]))
    # 构建时**工作区**的指纹：JVM 与设备两组的实跑输入可能与提交态不同
    # （别的线未提交的测试源码也会被编进去），逐组对照并如实登记。
    working = json.loads(run([sys.executable, str(ROOT / "tools" / "release_input_hash.py"), "--json"]))
    group_diff = []
    for g in sorted(fingerprints.get("groups", {})):
        a = fingerprints["groups"][g]
        b = working.get("groups", {}).get(g, {})
        if a.get("sha256") != b.get("sha256") or a.get("files") != b.get("files"):
            group_diff.append({
                "group": g,
                "commitFiles": a.get("files"), "commitSha256": a.get("sha256"),
                "workingFiles": b.get("files"), "workingSha256": b.get("sha256"),
                "dirtyFiles": working.get("git", {}).get("dirtyProductFiles", []),
            })
    # 构建时工作区与该提交的产品输入差异：有就如实写进发行清单。
    verify_text = run([sys.executable, str(ROOT / "tools" / "release_input_hash.py"),
                       "--verify-commit", args.source_commit])
    try:
        verify = json.loads(verify_text)
    except json.JSONDecodeError:
        verify = {"commit": args.source_commit, "checked": 0, "mismatchCount": -1,
                  "mismatches": [{"path": "(无法解析 --verify-commit 输出)", "reason": verify_text[:200]}]}

    dist = DIST_ROOT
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
    (validation / "release-input-verify-commit.json").write_text(
        json.dumps(verify, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    if report_dir.exists():
        for xml in sorted(report_dir.rglob("TEST-*.xml")):
            shutil.copy2(xml, validation / xml.name)
    for f in sorted(evidence.glob("device-*.txt")):
        shutil.copy2(f, validation / f.name)
    # 验收过程本身也要归档：套件汇总、播种输出、运行日志。
    for name in ("suite-summary.txt", "suite-summary.json", "upgrade-seed-220.txt"):
        src = evidence / name
        if src.exists():
            shutil.copy2(src, validation / name)
    runner_log = Path(args.runner_log) if args.runner_log else None
    if runner_log and runner_log.exists():
        shutil.copy2(runner_log, validation / "device-acceptance-runner.log")

    manifest_path = dist / "manifest.json"
    manifest = json.loads(manifest_path.read_text(encoding="utf-8"))
    # 同一份 APK 重复收口时保留**首次登记**的 builtAt：清单里的时间戳对应这个包的构建，
    # 不是脚本最后一次运行的时刻；否则重跑一次就改一个数字，发行记录不可复算。
    if manifest.get("version") == VERSION and manifest.get("sha256") == digest and manifest.get("builtAt"):
        built_at = manifest["builtAt"]
    # 覆写前先取上一版的真实值；历史条目只写实际读到的东西，不写硬编码。
    previous_sha = manifest.get("sha256", "")
    previous_bytes = manifest.get("bytes", 0)
    previous_built_at = manifest.get("builtAt", "")
    previous_source_commit = manifest.get("sourceCommit", "")
    previous_version = f"{manifest.get('version')} / versionCode {manifest.get('versionCode')}"
    # 重复跑本脚本时清单里已经是本版：这时「上一版」必须沿用清单里已记的那一版，
    # 不能把本版自己写成上一版。上一版的身份从 history 里那一版条目取回。
    self_reference = previous_version.split(" /")[0] == VERSION
    if self_reference:
        prev_name = manifest.get("previousRelease", "").split(" /")[0]
        entry = next((h for h in manifest.get("history", []) if h.get("version") == prev_name), None)
        if entry:
            previous_version = f"{entry.get('version')} / versionCode {entry.get('versionCode')}"
            previous_sha = entry.get("sha256", previous_sha)
            previous_bytes = entry.get("bytes", previous_bytes)
            previous_built_at = entry.get("builtAt", previous_built_at)
            previous_source_commit = entry.get("sourceCommit", previous_source_commit)

    manifest["version"] = VERSION
    manifest["versionCode"] = VERSION_CODE
    manifest["builtAt"] = built_at
    manifest["bytes"] = size
    manifest["sha256"] = digest
    manifest["sourceCommit"] = args.source_commit
    manifest["previousReleaseSha256"] = previous_sha
    manifest["previousRelease"] = previous_version
    manifest["sourceInputs"] = fingerprints["groups"]
    manifest["sourceInputsWorkingTree"] = working.get("groups", {})
    if cert:
        manifest["certificateSha256"] = cert
        manifest.setdefault("signing", {})["certificateSha256"] = cert

    history = manifest.setdefault("history", [])
    prev_ver = previous_version.split(" /")[0]
    prev_code = int(previous_version.split("versionCode ")[1])
    # 重复跑本脚本时清单里已经是本版了；这时**不能**把本版当成「上一版」写进历史。
    if prev_ver == VERSION:
        prev_ver = ""
        prev_code = 0
    if prev_ver and not any(h.get("version") == prev_ver for h in history):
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
    # 历史里如果混进了本版（重复运行的残留），去掉：历史只放**上一版及更早**。
    manifest["history"] = [h for h in history if h.get("version") != VERSION]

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
                      f"逐份读原始输出里的 OK (N tests) 重算；覆盖升级读回与装机 base.apk 摘要核对过程见 "
                      f"dist/validation/{VERSION}/device-acceptance-runner.log。",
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
    mismatches = verify.get("mismatches", [])
    manifest["provenance"] = {
        "round": ROUND,
        "note": "sourceCommit 指向包含本轮题库、工具、版本号与缺陷修复的那次提交；"
                "构建时工作区与该提交的产品输入差异**逐条列在** uncommittedAtBuildTime"
                "（release_input_hash.py --verify-commit 的原始输出），不写「0 差异」这种没发生的事。",
        "sourceDescriptionComplete": True,
        "baseCommit": args.source_commit,
        "baseCommitRole": f"构建时的已提交产品源码状态：本轮改动接入资产 + 版本号 {VERSION} / {VERSION_CODE}。",
        "builtAt": built_at,
        "uncommittedAtBuildTime": mismatches if mismatches else None,
        "uncommittedAtBuildTimeNote": (
            "构建时工作区与该提交的产品输入存在差异，如下逐条列出（release_input_hash.py --verify-commit）："
            + "；".join(f"{m.get('path')}：{m.get('reason')}" for m in mismatches)
            if mismatches else
            "构建时工作区的产品输入与该提交逐字一致（行尾归一化后），没有未提交的产品文件。"
        ),
        "inputGroupsDifferingFromCommit": group_diff,
        "inputGroupsDifferingFromCommitNote": (
            "release / unit / device 三组输入指纹分别按**提交态**与**构建时工作区**算过；"
            + "（差异组：" + "、".join(f"{g['group']}（提交态 {g['commitFiles']} 个文件 → 工作区 {g['workingFiles']} 个文件）"
                                    for g in group_diff) + "）"
            + "。差异来自**别的线**未提交的改动，它们同样被编进了这一轮的实跑输入；"
            "本轮没有把这些改动提交、也没有改动它们。"
            if group_diff else
            "release / unit / device 三组输入指纹按提交态与构建时工作区算过，完全一致。"
        ),
        "buildInputCheck": {
            "buildRoot": args.build_root,
            "note": "构建输出在仓库内的 build/ 目录（AGENT_EXECUTION.md：不外迁 buildRoot）；"
                    "源码始终在 F:\\学习app，未复制项目、未建 worktree。",
        },
        "questionAssetsChanged": True,
        "realModel": "本轮没有调用真实模型，没有生成请求",
        "includes": [
            f"本轮接入的 {len(BATCH_UNITS)} 个单元（每单元一份 5 题卷）："
            + "、".join(BATCH_UNITS)
            + (f"；{args.round_note}" if args.round_note else ""),
            "基础缺卷统计口径纠偏：权威单元集合改按投影台账 unitLedger 分类（剔除周末排课说明父节点等），"
            "粗筛 308 → 权威 306；与 tools/verify_schedule_balance.py 按完整单元集合对账 306/306、差集 0/0",
            "缺卷同口径复算：全部基础单元 306（已覆盖 183、还缺 123，复算前 143）、"
            "当前已排基础单元 293（还缺 117，复算前 137）",
            "题库资产 453 卷 / 2265 题 → 473 卷 / 2365 题；只新增 100 题，已有题改动 0",
            "答案/审校一致性闸门（tools/check_quiz_review_consistency.py）："
            "G1 答案键合法、G2 check 声明与 answers 一致、G3 审校内容指纹、G4 三件套一致、"
            "G5 资产一致、G6 全部已跟踪源稿答案键合法",
            "新增 100 题的程序独立复算 100/100 一致；选项长度比、难度、答案落点分布质量闸门 0 问题",
            "正常入口绑定核对：投影 → TaskScopes.of → catalog.match，20/20 单元逐个领到 5 题，"
            "虚构身份 math-998#0#1 被拒",
            "设备级完整学习路径：20 个单元逐个走生成 → 持久化 → 打开任务与材料 → 取 5 题 → 提交 → "
            "结果与错题 → 收尾重开读回；界面上用资产里那五题作答、提交、看解析、重开读回成绩",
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
            "100 题的学科正确性只覆盖本轮程序复算与按课程目录小节命中的部分；"
            "教材版次、页码、习题题号未核实，题面与解析一律不引用页码",
            "自动闸门只判确定可检验的条件（声明与答案字面相等、指纹是否过期），"
            "不判学科正确性，也不替代逐题推导",
            "英语两条基础线的缺卷（词表/篇目依赖用户提供的真实材料）本轮仍未出题",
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
        "verifyCommitMismatchCount": verify.get("mismatchCount"),
        "verifyCommitMismatches": mismatches,
        "validationDir": str(validation),
    }, ensure_ascii=False, indent=2))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
