#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""tools/finalize_release.py 的回归检查（发行收口工具的持久自测）。

必须覆盖的 7 条：
  R1 首次收口：上一版身份写对（版本 / versionCode / SHA-256），history 里出现上一版条目。
  R2 重复收口：再跑一次，**输出逐字不变**。
  R3 HEAD 前移但 source-commit 不变：清单里的输入指纹仍绑定 source-commit，不跟着 HEAD 变。
  R4 上一版身份：previousRelease / previousReleaseSha256 与上一版真实产物一致。
  R5 history 无本版自指：历史里不能出现本版条目。
  R6 同包 builtAt 稳定：同一个 APK 重复收口，builtAt 不变。
  R7 错误来源提交被拒：提交不存在时必须非零退出，且**不写**发行清单。

外加：
  R8 清单里的关键数字可由原始证据独立复算（JUnit XML / 设备原始输出 / lint XML / APK 摘要）。
  R9 清单里的题库数字可由**候选包自己的 assets**复算；本批单元必须逐个在包里、各 5 题。
  R10 反例：候选包里没有的单元必须被拒（退出码非零，且不写发行清单）。
  R11 额外证据目录（升级三路径逐次留档等）会被整体归档进 dist/validation/<版本>/；
      目录不存在必须被拒（且不写发行清单）。

用法：python tools/test_finalize_release.py
临时产物只落 build/<批次>/ 下的临时目录。
"""
from __future__ import annotations

import hashlib
import json
import os
import re
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
TOOL = ROOT / "tools" / "finalize_release.py"
APK = ROOT / "dist" / "YanXu.apk"          # 当前已发布的正式包（与 dist/manifest.json 同批）
LIVE_MANIFEST = ROOT / "dist" / "manifest.json"
# 下面这组是**自测自己的假上一版清单**（写进临时 dist 里喂给工具），不是线上上一版。
PREV_VERSION = "2.0.23"
PREV_CODE = 66
PREV_SHA = "ee30cacd563c1073c13d28890129e58c54820db64e7bcbd35ba575947d38bf62"
PREV_BYTES = 20578569
PREV_COMMIT = "10b86ada43def795f48fa969e93496d9197473d4"
OLD_SOURCE_COMMIT = "0b27094eda7de31be377bf3e8446ab42c05e0e23"  # 合并他线之前的提交


def load_live_release() -> dict:
    """从**当前已发布的正式包**读出本自测要用的版本号、本批单元与批次名。

    不能写死某个版本：写死的话，每次正式发行把 dist/ 换成新包，这个自测就会
    因为「包内版本与预期不一致」整体失效（自测自己会变成过期的东西）。
    口径改为：dist/manifest.json 与 dist/YanXu.apk 永远是同一批，自测按它们
    当前登记的身份走；断言语义不变（包内版本必须与登记一致，本批单元必须逐个在包里）。
    """
    if not LIVE_MANIFEST.is_file():
        raise SystemExit(f"找不到 {LIVE_MANIFEST}，本自测无法运行")
    live = json.loads(LIVE_MANIFEST.read_text(encoding="utf-8"))
    units = list((live.get("questionAssets") or {}).get("batchUnitList") or [])
    if not units:
        raise SystemExit(f"{LIVE_MANIFEST} 里没有 questionAssets.batchUnitList，本自测无法运行")
    return {
        "version": str(live.get("version") or ""),
        "versionCode": int(live.get("versionCode") or 0),
        "batchUnits": units,
        "round": str((live.get("provenance") or {}).get("round") or "foundation-next20b-20261024"),
    }


LIVE = load_live_release()
VERSION = LIVE["version"]
VERSION_CODE = LIVE["versionCode"]
BATCH_UNITS = LIVE["batchUnits"]
ROUND = LIVE["round"]

results: list[tuple[bool, str, str]] = []


def check(ok: bool, name: str, detail: str) -> None:
    results.append((bool(ok), name, detail))


def run_tool(dist: Path, evidence: Path, unit_report: Path, lint_report: Path,
             runner_log: Path, source_commit: str, batch_units: list | None = None,
             extra_evidence: list | None = None) -> subprocess.CompletedProcess:
    cmd = [
        sys.executable, str(TOOL),
        "--version", VERSION, "--version-code", str(VERSION_CODE),
        "--round", ROUND,
        "--dist-root", str(dist),
        "--apk", str(APK),
        "--build-root", str(dist),
        "--source-commit", source_commit,
        "--unit-report", str(unit_report),
        "--lint-report", str(lint_report),
        "--device-evidence", str(evidence),
        "--runner-log", str(runner_log),
        "--batch-units", ",".join(batch_units if batch_units is not None else BATCH_UNITS),
    ]
    for spec in (extra_evidence or []):
        cmd += ["--extra-evidence", spec]
    env = dict(os.environ, PYTHONIOENCODING="utf-8")
    return subprocess.run(cmd, cwd=ROOT, capture_output=True, text=True, encoding="utf-8", env=env)


def build_evidence(tmp: Path) -> tuple[Path, Path, Path, Path]:
    evidence = tmp / "evidence"
    evidence.mkdir(parents=True)
    (evidence / "device-a.txt").write_text("INSTRUMENTATION_STATUS: class=cn.yanxu.study.ATest\nOK (2 tests)\n", encoding="utf-8")
    (evidence / "device-b.txt").write_text("INSTRUMENTATION_STATUS: class=cn.yanxu.study.BTest\nOK (3 tests)\n", encoding="utf-8")

    unit_report = tmp / "test-results"
    unit_report.mkdir()
    (unit_report / "TEST-alpha.xml").write_text(
        '<?xml version="1.0" encoding="UTF-8"?>\n'
        '<testsuite name="alpha" tests="2" failures="0" errors="0" skipped="0">\n'
        '  <testcase classname="alpha" name="a"/>\n</testsuite>\n', encoding="utf-8")
    (unit_report / "TEST-beta.xml").write_text(
        '<?xml version="1.0" encoding="UTF-8"?>\n'
        '<testsuite name="beta" tests="3" failures="0" errors="0" skipped="0">\n'
        '  <testcase classname="beta" name="b"/>\n</testsuite>\n', encoding="utf-8")

    lint_report = tmp / "lint.xml"
    lint_report.write_text(
        '<?xml version="1.0" encoding="UTF-8"?>\n<issues>\n'
        '  <issue id="W1" severity="Warning" message="a"/>\n'
        '  <issue id="W2" severity="Warning" message="b"/>\n'
        '</issues>\n', encoding="utf-8")

    runner_log = tmp / "runner.log"
    runner_log.write_text("fake acceptance log\n", encoding="utf-8")
    return evidence, unit_report, lint_report, runner_log


def seed_manifest(dist: Path) -> None:
    dist.mkdir(parents=True, exist_ok=True)
    (dist / "manifest.json").write_text(json.dumps({
        "version": PREV_VERSION,
        "versionCode": PREV_CODE,
        "sha256": PREV_SHA,
        "bytes": PREV_BYTES,
        "builtAt": "2026-10-23T22:07:34+08:00",
        "sourceCommit": PREV_COMMIT,
        "history": [],
    }, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")


def fingerprint_of(commit: str) -> dict:
    p = subprocess.run([sys.executable, str(ROOT / "tools" / "release_input_hash.py"),
                        "--from-git", "--commit", commit, "--json"],
                       cwd=ROOT, capture_output=True, text=True, encoding="utf-8")
    return json.loads(p.stdout)["groups"]


def main() -> int:
    if not APK.exists():
        print(f"找不到当前正式包 {APK}，本自测无法运行", file=sys.stderr)
        return 2

    # 临时产物只落仓库 build/ 内（AGENT_EXECUTION.md：不外迁 buildRoot）。
    scratch = ROOT / "build" / "finalize-release-selftest"
    scratch.mkdir(parents=True, exist_ok=True)
    tmp = Path(tempfile.mkdtemp(prefix="finalize-selftest-", dir=str(scratch)))
    try:
        dist = tmp / "dist"
        evidence, unit_report, lint_report, runner_log = build_evidence(tmp)
        seed_manifest(dist)
        manifest_path = dist / "manifest.json"

        head_commit = subprocess.run(["git", "rev-parse", "HEAD"], cwd=ROOT,
                                     capture_output=True, text=True).stdout.strip()

        # R1 首次收口
        r1 = run_tool(dist, evidence, unit_report, lint_report, runner_log, head_commit)
        check(r1.returncode == 0, "R1 首次收口退出码 0", f"rc={r1.returncode} {r1.stderr.strip()[:200]}")
        if r1.returncode != 0:
            print(r1.stdout[-2000:], r1.stderr[-2000:])
            raise SystemExit(1)
        m1 = manifest_path.read_bytes()
        j1 = json.loads(m1.decode("utf-8"))
        check(j1["version"] == VERSION and j1["versionCode"] == VERSION_CODE,
              "R1 本版身份正确", f"{j1['version']}/{j1['versionCode']}")
        # R4 上一版身份
        check(j1["previousRelease"] == f"{PREV_VERSION} / versionCode {PREV_CODE}",
              "R4 previousRelease 是上一版", j1["previousRelease"])
        check(j1["previousReleaseSha256"] == PREV_SHA,
              "R4 previousReleaseSha256 是上一版真实摘要", j1["previousReleaseSha256"])
        hist = j1.get("history", [])
        check(any(h.get("version") == PREV_VERSION for h in hist),
              "R1 history 里有上一版条目", f"history={[h.get('version') for h in hist]}")
        # R5 history 无本版自指
        check(not any(h.get("version") == VERSION for h in hist),
              "R5 history 无本版自指条目", f"history={[h.get('version') for h in hist]}")
        check(j1["tests"]["unit"] == 5 and j1["tests"]["unitClasses"] == 2,
              "R1 JVM 数字来自 JUnit XML", f"classes={j1['tests']['unitClasses']} tests={j1['tests']['unit']}")
        check(j1["tests"]["device"] == 5 and j1["tests"]["deviceSuites"] == 2,
              "R1 设备数字来自原始输出", f"suites={j1['tests']['deviceSuites']} cases={j1['tests']['device']}")
        check(j1["lint"]["lintDebug"] == "0 errors, 2 warnings, 0 hints",
              "R1 lint 数字来自 lint XML", j1["lint"]["lintDebug"])

        # R2 重复收口：输出逐字不变
        r2 = run_tool(dist, evidence, unit_report, lint_report, runner_log, head_commit)
        check(r2.returncode == 0, "R2 重复收口退出码 0", f"rc={r2.returncode}")
        m2 = manifest_path.read_bytes()
        check(m1 == m2, "R2 重复收口输出逐字不变",
              f"{len(m1)}B vs {len(m2)}B" + ("" if m1 == m2 else " → 有差异"))
        # R6 builtAt 稳定
        j2 = json.loads(m2.decode("utf-8"))
        check(j1["builtAt"] == j2["builtAt"], "R6 同包 builtAt 稳定", f"{j1['builtAt']} -> {j2['builtAt']}")

        # R3 HEAD 前移但 source-commit 不变：指纹仍绑定 source-commit
        r3 = run_tool(dist, evidence, unit_report, lint_report, runner_log, OLD_SOURCE_COMMIT)
        check(r3.returncode == 0, "R3 换 source-commit 收口成功", f"rc={r3.returncode}")
        j3 = json.loads(manifest_path.read_text(encoding="utf-8"))
        want = fingerprint_of(OLD_SOURCE_COMMIT)
        check(j3["sourceInputs"] == want, "R3 清单指纹绑定 source-commit",
              f"release={j3['sourceInputs']['release']['sha256'][:12]}")
        head_fp = fingerprint_of(head_commit)
        check(j3["sourceInputs"]["release"]["sha256"] != head_fp["release"]["sha256"],
              "R3 指纹不跟着 HEAD 变",
              f"source-commit={OLD_SOURCE_COMMIT[:8]} vs HEAD={head_commit[:8]}")
        check(j3["builtAt"] == j1["builtAt"], "R6 换 source-commit 后 builtAt 仍稳定",
              f"{j1['builtAt']} -> {j3['builtAt']}")
        # R5 再确认一次
        check(not any(h.get("version") == VERSION for h in j3.get("history", [])),
              "R5 再次收口后 history 仍无本版自指",
              f"history={[h.get('version') for h in j3.get('history', [])]}")

        # R7 错误来源提交被拒，且不写清单
        before = manifest_path.read_bytes()
        r4 = run_tool(dist, evidence, unit_report, lint_report, runner_log, "deadbeef" * 5)
        after = manifest_path.read_bytes()
        check(r4.returncode != 0, "R7 错误来源提交被拒", f"rc={r4.returncode}")
        check(before == after, "R7 被拒时没有改动发行清单",
              "清单未变" if before == after else "清单被改了！")

        # R10 本批单元不在候选包里时必须被拒（反例：清单里塞一个包内没有的单元）
        before = manifest_path.read_bytes()
        r5 = run_tool(dist, evidence, unit_report, lint_report, runner_log, head_commit,
                      batch_units=BATCH_UNITS + ["math-998#0"])
        after = manifest_path.read_bytes()
        check(r5.returncode != 0, "R10 候选包里没有的单元被拒", f"rc={r5.returncode}")
        check(before == after, "R10 被拒时没有改动发行清单",
              "清单未变" if before == after else "清单被改了！")

        # R8 关键数字独立复算
        validation = dist / "validation" / VERSION
        classes = tests = failures = errors = skipped = 0
        for xml in sorted(validation.glob("TEST-*.xml")):
            head_text = xml.read_text(encoding="utf-8", errors="replace")[:2000]
            classes += 1
            for key in ("tests", "failures", "errors", "skipped"):
                mm = re.search(key + r'="(\d+)"', head_text)
                val = int(mm.group(1)) if mm else 0
                if key == "tests":
                    tests += val
                elif key == "failures":
                    failures += val
                elif key == "errors":
                    errors += val
                else:
                    skipped += val
        check(j3["tests"]["unitClasses"] == classes and j3["tests"]["unit"] == tests
              and j3["tests"]["unitFailed"] == failures + errors,
              "R8 JVM 数字可由归档 XML 复算", f"{classes} 类 / {tests} 例 / 失败 {failures + errors}")
        suites = cases = 0
        for f in sorted(validation.glob("device-*.txt")):
            mm = re.search(r"^OK \((\d+) tests?\)", f.read_text(encoding="utf-8", errors="replace"), re.M)
            if mm:
                suites += 1
                cases += int(mm.group(1))
        check(j3["tests"]["deviceSuites"] == suites and j3["tests"]["device"] == cases,
              "R8 设备数字可由归档原始输出复算", f"{suites} 套 / {cases} 例")
        apk_sha = hashlib.sha256(APK.read_bytes()).hexdigest()
        check(j3["sha256"] == apk_sha and j3["bytes"] == APK.stat().st_size,
              "R8 包身份与实际 APK 一致", f"{apk_sha[:12]} / {APK.stat().st_size}B")

        # R9 清单里的题库数字可由**候选包自己的 assets**复算；本批单元必须逐个在包里、各 5 题。
        import zipfile
        with zipfile.ZipFile(APK) as zf:
            name = next(n for n in zf.namelist() if n.endswith("horizon_task_quizzes.json"))
            payload = json.loads(zf.read(name).decode("utf-8"))
        papers = payload.get("papers") or []
        qa = j3.get("questionAssets") or {}
        check(qa.get("papers") == len(papers)
              and qa.get("questions") == sum(len(p.get("questions") or []) for p in papers),
              "R9 清单题库数字可由候选包 assets 复算",
              f"清单 {qa.get('papers')} 卷 / {qa.get('questions')} 题，"
              f"包里 {len(papers)} 卷 / {sum(len(p.get('questions') or []) for p in papers)} 题")
        by_unit = {str(p.get("unitId") or ""): len(p.get("questions") or []) for p in papers}
        bad_units = [u for u in BATCH_UNITS if by_unit.get(u) != 5]
        check(not bad_units, "R9 本批单元在候选包里逐个存在且各 5 题", f"不合格单元：{bad_units}")
        check(qa.get("batchUnitList") == BATCH_UNITS and qa.get("batchUnitsVerifiedInApk") is True,
              "R9 清单登记了本批单元清单并标注已回包核对",
              f"batchUnits={qa.get('batchUnits')}")

        # R11 额外证据目录会被整体归档进 dist/validation/<版本>/；目录不存在必须被拒。
        extra_dir = tmp / "extra-evidence"
        extra_dir.mkdir()
        (extra_dir / "path-B-run-1.txt").write_text("path B run 1 evidence\n", encoding="utf-8")
        r6 = run_tool(dist, evidence, unit_report, lint_report, runner_log, head_commit,
                      extra_evidence=["upgrade-paths=" + str(extra_dir)])
        check(r6.returncode == 0, "R11 额外证据目录归档成功", f"rc={r6.returncode}")
        archived = validation / "upgrade-paths" / "path-B-run-1.txt"
        check(archived.is_file(), "R11 归档文件确实落在 validation 目录里", str(archived))
        before = manifest_path.read_bytes()
        r7 = run_tool(dist, evidence, unit_report, lint_report, runner_log, head_commit,
                      extra_evidence=["upgrade-paths=" + str(tmp / "no-such-dir")])
        after = manifest_path.read_bytes()
        check(r7.returncode != 0, "R11 不存在的额外证据目录被拒", f"rc={r7.returncode}")
        check(before == after, "R11 被拒时没有改动发行清单",
              "清单未变" if before == after else "清单被改了！")

        passed = sum(1 for ok, _, _ in results if ok)
        for ok, name, detail in results:
            print(f"[{'通过' if ok else '失败'}] {name} — {detail}")
        print(f"\n回归自测：已跑 {len(results)} 项，通过 {passed} 项，失败 {len(results) - passed} 项")
        return 0 if passed == len(results) else 1
    finally:
        shutil.rmtree(tmp, ignore_errors=True)


if __name__ == "__main__":
    raise SystemExit(main())
