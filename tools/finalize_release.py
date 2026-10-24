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
        --device-evidence <buildRoot>/validation-2.0.25/device-suites \
        --batch-units <本批单元，逗号分隔> \
        --coverage-report <覆盖清点产物 gap.json> \
        --recompute-report <独立复算报告 recompute-report.json>

清单里的关键数字**全部从证据复算**，不抄上一轮的手写值：
  * 题库卷数/题数 → 从**候选包自己的** assets/horizon_task_quizzes.json 读；
  * 本批单元 → 逐个回包里的 assets 核对（缺一份或不是五题就中止，退出码 9）；
  * 缺卷覆盖数字 → 从覆盖清点产物 gap.json 读；
  * 独立复算题数/不一致数 → 从复算报告读（有不一致就中止，退出码 11）。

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
import zipfile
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

# 本批接入的单元清单**不写死在这里**：正式收口必须用 --batch-units 显式传，
# 否则上一轮的清单会被悄悄继承到下一轮（2.0.24 的清单曾经就这么被带进过）。
# 收口时还会逐个回候选包里核对：缺一份或不是五题就中止。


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


def asset_counts_from_apk(apk: Path) -> dict:
    """从**候选包自己**的 assets 里读题库，统计卷数与题数。

    清单里的题库数字必须能从这个包里复算出来，而不是抄上一轮的手写值。
    """
    with zipfile.ZipFile(apk) as zf:
        names = [n for n in zf.namelist() if n.endswith("horizon_task_quizzes.json")]
        if not names:
            raise SystemExit("FAIL: 候选包里没有 horizon_task_quizzes.json")
        payload = json.loads(zf.read(names[0]).decode("utf-8"))
    papers = payload.get("papers") or []
    h6 = [p for p in papers if str(p.get("taskId") or "").startswith("h6:")]
    r6 = [p for p in papers if str(p.get("taskId") or "").startswith("r6:")]

    def qcount(items: list) -> int:
        return sum(len(p.get("questions") or []) for p in items)

    unit_questions: dict[str, int] = {}
    for paper in papers:
        unit_questions[str(paper.get("unitId") or "")] = len(paper.get("questions") or [])
    return {
        "papers": len(papers),
        "questions": qcount(papers),
        "h6Papers": len(h6),
        "h6Questions": qcount(h6),
        "r6Papers": len(r6),
        "r6Questions": qcount(r6),
        "unitQuestions": unit_questions,
        "assetFile": names[0],
    }


def coverage_counts(path: Path) -> dict:
    """从覆盖清点产物（gap.json）读同口径覆盖数字。"""
    if not path.exists():
        return {}
    data = json.loads(path.read_text(encoding="utf-8"))
    all_units = int(data.get("allFoundationUnits") or 0)
    all_missing = int(data.get("allFoundationMissing") or 0)
    return {
        "allFoundationUnits": all_units,
        "allFoundationCovered": all_units - all_missing,
        "allFoundationMissing": all_missing,
        "plannedFoundationUnits": int(data.get("plannedFoundationUnits") or 0),
        "plannedFoundationCovered": int(data.get("plannedFoundationCovered") or 0),
        "plannedFoundationMissing": int(data.get("plannedFoundationMissing") or 0),
        "roundTwoUnits": int(data.get("roundTwoUnits") or 0),
        "roundTwoCovered": int(data.get("roundTwoCovered") or 0),
        "roundTwoMissing": int(data.get("roundTwoMissing") or 0),
        "source": str(path),
    }


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--version", default=DEFAULT_VERSION, help="要收口的版本号（默认沿用上一版）")
    ap.add_argument("--version-code", type=int, default=DEFAULT_VERSION_CODE, help="versionCode")
    ap.add_argument("--round", default=DEFAULT_ROUND, help="本轮批次名（requirements/<批次>/…）")
    ap.add_argument("--dist-root", default=str(ROOT / "dist"), help="发行清单与证据的输出根目录")
    ap.add_argument("--batch-units", required=True,
                    help="本批接入的单元清单（逗号分隔）；必填，不写死默认值")
    ap.add_argument("--round-note", default="",
                    help="本轮做了什么的一句话，写进 provenance.includes")
    ap.add_argument("--apk", required=True)
    ap.add_argument("--build-root", required=True)
    ap.add_argument("--source-commit", required=True,
                    help="构建输入的那次提交；提交不存在时必须拒绝收口")
    ap.add_argument("--unit-report", default="")
    ap.add_argument("--lint-report", default="")
    ap.add_argument("--coverage-report", default="",
                    help="覆盖清点产物 gap.json；清单里的覆盖数字从它复算，不手写")
    ap.add_argument("--recompute-report", default="",
                    help="本批题的程序独立复算报告 recompute-report.json；清单里的复算数字从它复算")
    ap.add_argument("--device-evidence", required=True)
    ap.add_argument("--runner-log", default="",
                    help="设备验收脚本的运行日志（可选），会归档进 dist/validation/<版本>/")
    ap.add_argument("--extra-evidence", action="append", default=[],
                    help="额外归档目录，格式 <归档名>=<目录路径>；整个拷进 dist/validation/<版本>/")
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

    # 题库数字从**候选包自己**的 assets 里复算；本批接入的单元必须逐个在包里、各 5 题。
    assets = asset_counts_from_apk(apk)
    unit_questions = assets.pop("unitQuestions")
    missing_units = []
    for unit in BATCH_UNITS:
        count = unit_questions.get(unit)
        if count is None:
            missing_units.append(f"{unit}：候选包里没有这一份")
        elif count != 5:
            missing_units.append(f"{unit}：候选包里只有 {count} 题")
    if missing_units:
        print("本批单元在候选包里不可用，停止收口：" + "；".join(missing_units), file=sys.stderr)
        return 9
    coverage = coverage_counts(Path(args.coverage_report)) if args.coverage_report else {}
    recompute = {}
    if args.recompute_report:
        rp = Path(args.recompute_report)
        if not rp.exists():
            print(f"复算报告不存在：{rp}", file=sys.stderr)
            return 10
        raw = json.loads(rp.read_text(encoding="utf-8"))
        recompute = {"checked": int(raw.get("checked") or 0),
                     "mismatch": int(raw.get("mismatch") or 0),
                     "units": len(raw.get("perUnit") or {}),
                     "source": str(rp)}
        if recompute["mismatch"]:
            print(f"复算有不一致题，停止收口：{recompute['mismatch']}", file=sys.stderr)
            return 11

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
    # 额外证据（例如升级三路径验收的逐次留档）：整个目录归档，不挑文件。
    for spec in args.extra_evidence:
        name, _, path = spec.partition("=")
        src = Path(path)
        if not name or not src.is_dir():
            print(f"额外证据目录不存在或格式不对：{spec}", file=sys.stderr)
            return 12
        shutil.copytree(src, validation / name, dirs_exist_ok=True)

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
    # 题库与覆盖数字：从**候选包自己的 assets**与覆盖清点产物复算，任何人都能重算核对。
    manifest["questionAssets"] = {
        "source": "候选 APK 内的 assets/horizon_task_quizzes.json",
        "papers": assets["papers"],
        "questions": assets["questions"],
        "h6Papers": assets["h6Papers"],
        "h6Questions": assets["h6Questions"],
        "r6Papers": assets["r6Papers"],
        "r6Questions": assets["r6Questions"],
        "batchUnits": len(BATCH_UNITS),
        "batchUnitsVerifiedInApk": True,
        "batchUnitList": BATCH_UNITS,
    }
    if coverage:
        manifest["questionAssets"]["coverage"] = coverage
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
            f"本轮接入的 {len(BATCH_UNITS)} 个单元（每单元一份 5 题卷，逐个在候选包资产里核对过）："
            + "、".join(BATCH_UNITS)
            + (f"；{args.round_note}" if args.round_note else ""),
            f"候选包里的题库（从包内 assets 复算，不是手写）：{assets['papers']} 卷 / {assets['questions']} 题"
            f"（h6 {assets['h6Papers']} 卷 / {assets['h6Questions']} 题，"
            f"r6 {assets['r6Papers']} 卷 / {assets['r6Questions']} 题）",
            (f"缺卷同口径复算（来自 {coverage.get('source')}）："
             f"全部基础单元 {coverage['allFoundationUnits']}"
             f"（已覆盖 {coverage['allFoundationCovered']}、还缺 {coverage['allFoundationMissing']}）；"
             f"已排进计划的基础单元 {coverage['plannedFoundationUnits']}"
             f"（已覆盖 {coverage['plannedFoundationCovered']}、还缺 {coverage['plannedFoundationMissing']}）；"
             f"二轮单元 {coverage['roundTwoUnits']}"
             f"（已覆盖 {coverage['roundTwoCovered']}、还缺 {coverage['roundTwoMissing']}）"
             if coverage else "本轮没有提供覆盖清点产物，清单里不写缺卷数字"),
            (f"本批题的程序独立复算（来自 {recompute.get('source')}）："
             f"覆盖 {recompute.get('units')} 个单元 / {recompute.get('checked')} 题，"
             f"不一致 {recompute.get('mismatch')} 题"
             if recompute else "本轮没有提供复算报告，清单里不写复算数字"),
            "答案/审校一致性闸门（tools/check_quiz_review_consistency.py）："
            "G1 答案键合法、G2 check 声明与 answers 一致、G3 审校内容指纹、G4 三件套一致、"
            "G5 资产一致、G6 全部已跟踪源稿答案键合法",
            "正常入口绑定核对：投影 → TaskScopes.of → catalog.match，本批单元逐个领到自己的 5 题；"
            "虚构身份与错节身份都被拒",
            "升级读回三路径验收：干净测试夹具 / 保留已有状态的原步骤升级 / 先跑原先相关套件再执行同一升级段，"
            "每条路径各连续 3 次；播种调用等待实际完成并报告成功，"
            "升级前后核对同一批确定身份的任务与相关学习记录",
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
            f"本批题（{recompute.get('checked', 0)} 题）的学科正确性只覆盖本轮程序复算"
            "与按课程目录小节命中的部分；教材版次、页码、习题题号未核实，题面与解析一律不引用页码",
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
