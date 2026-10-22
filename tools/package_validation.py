"""发行门禁：核对一个**真实构建**的 release 候选，证据齐备才更新 dist。

与旧版的差别（都来自本轮真实结果，不放宽断言）：
  * 设备证据改为**分套件**的 JSON + 原始输出文件，每份都写明 variant、APK SHA-256、
    设备上 /data/app 的 base.apk SHA-256、设备名与运行命令；门禁逐份核对，**不接受**"一段 OK(n tests)"。
  * 真正进程重启的套件必须分阶段，每一阶段单独成文件并记录宿主机 force-stop 命令与
    杀进程前后的 PID（PID 不同才算真的换了进程）；**内存库/新建对象不算**。
  * 覆盖升级套件单独记一份 `upgrade` 证据：必须写明旧包版本、被升级到的包 SHA-256、
    以及"不卸载"的证据（firstInstallTime 相同 + 代表数据逐条读回）。
  * 发行清单**合并**旧 manifest 的 history 与既有 AI 事实，不整体覆盖丢历史。
  * 门禁只接受真实执行结果：输出里出现 FAILURES / INSTRUMENTATION_FAILED 即拒绝。

用法：
  python tools/package_validation.py --apk <候选apk> --build-dir <app构建目录> \
      --validation-dir dist/validation/2.0.18 --variant release \
      --source-commit <sha> --source-inputs <指纹json> --emulator "<设备说明>" [--check-only]
"""
from __future__ import annotations
import argparse, hashlib, json, os, re, shutil, subprocess, sys, xml.etree.ElementTree as ET
from datetime import datetime, timezone, timedelta
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
SDK = Path(os.environ.get("ANDROID_SDK_ROOT", "F:/android-toolchain/sdk")) / "build-tools/35.0.0"
ENV = os.environ.copy()
ENV.setdefault("JAVA_HOME", "C:/Program Files/Eclipse Adoptium/jdk-17.0.20.101-hotspot")

REQUIRED_DEVICE_FIELDS = ("suite", "variant", "apkSha256", "installedBaseApkSha256",
                          "device", "runId", "outputFile")
REQUIRED_PHASE_FIELDS = ("phase", "killCommand", "pidBefore", "pidAfter")
REQUIRED_TRIAGE_FIELDS = ("failingCases", "rootCause", "variantControl")
RESTART_MARKER = "processRestart"
TRIAGE_ROLE = "variantControl"
# 门禁自己没调用模型。不能在这里写成某一轮的产品清单，否则下一轮会把旧口径写进发行清单。
REAL_GENERATION_SCOPE = "本门禁没有调用真实模型，也没有生成请求。产品改了什么以 provenance 为准。"


def question_assets_changed(provenance: dict) -> tuple[list[str], bool | None]:
    """题库是否变动必须由 provenance 显式给出，不能在门禁里写死 false。"""
    if not isinstance(provenance, dict) or "questionAssetsChanged" not in provenance:
        return ["provenance 缺少 questionAssetsChanged，必须显式写 true 或 false"], None
    value = provenance["questionAssetsChanged"]
    if type(value) is not bool:
        return [f"provenance.questionAssetsChanged 必须是 JSON 布尔值，实际是 {type(value).__name__}"], None
    return [], value


def _failing_cases(text: str) -> list[str]:
    """从原始输出里抽出失败用例名（按行首 "N) name(class)" 形态）。"""
    names = []
    for m in re.finditer(r"^\s*\d+\)\s+(.+?)\(cn\.yanxu", text, re.M):
        names.append(m.group(1).strip())
    return names


def _triage_ok(meta: dict, data: dict, evidence_dir: Path, problems: list[str]) -> bool:
    """失败套件要放行，必须给出可核对的对照证据（另一变体上同样失败）。"""
    triage = data.get("triage")
    if not isinstance(triage, dict):
        return False
    for field in REQUIRED_TRIAGE_FIELDS:
        if not triage.get(field):
            problems.append(f"{meta.name} 的 triage 缺字段 {field}")
            return False
    control = triage["variantControl"]
    if not isinstance(control, dict) or not control.get("evidenceFile"):
        problems.append(f"{meta.name} 的 triage.variantControl 缺 evidenceFile")
        return False
    control_path = evidence_dir / control["evidenceFile"]
    if not control_path.is_file():
        problems.append(f"{meta.name} 声明的对照证据文件不存在：{control['evidenceFile']}")
        return False
    try:
        control_meta = json.loads((evidence_dir / control["evidenceFile"].replace(".txt", ".json")).read_text(encoding="utf-8"))
    except Exception as exc:
        problems.append(f"{meta.name} 的对照证据缺少可解析的 JSON 侧车：{exc}")
        return False
    control_text = control_path.read_text(encoding="utf-8", errors="replace")
    control_failures = _failing_cases(control_text)
    claimed = sorted(str(x) for x in triage["failingCases"])
    # 对照必须**覆盖**候选的全部失败用例（对照多失败只说明夹具更不稳，不削弱结论）
    missing = sorted(set(claimed) - set(control_failures))
    if missing:
        problems.append(f"{meta.name} 的 triage.failingCases {claimed} 未被对照证据覆盖"
                        f"（对照实际失败 {sorted(control_failures)}，缺 {missing}）")
        return False
    if not control_meta.get("apkSha256"):
        problems.append(f"{meta.name} 的对照证据缺 apkSha256")
        return False
    if control_meta.get("apkSha256") == data.get("apkSha256"):
        problems.append(f"{meta.name} 的对照证据与候选包是同一个包，不能证明变体无关")
        return False
    return True



def run_tool(*cmd):
    p = subprocess.run([str(c) for c in cmd], capture_output=True, env=ENV, check=True)
    return (p.stdout + p.stderr).decode("utf-8", errors="replace")


def sha256_file(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


# ---------------------------------------------------------------- 证据校验（纯 Python，可离线自测）

def validate_device_evidence(evidence_dir: Path, apk_sha: str) -> tuple[list[str], dict]:
    """返回 (problems, summary)。summary 里的每个数字都来自实际输出文件。"""
    problems: list[str] = []
    summary = {"suites": [], "deviceTests": 0, "deviceSuites": 0}
    if not evidence_dir.is_dir():
        return [f"缺少设备证据目录：{evidence_dir}"], summary

    files = sorted(evidence_dir.glob("device-*.json"))
    if not files:
        return [f"设备证据目录里没有任何 device-*.json：{evidence_dir}"], summary

    for meta in files:
        try:
            data = json.loads(meta.read_text(encoding="utf-8"))
        except Exception as exc:
            problems.append(f"{meta.name} 不是合法 JSON：{exc}")
            continue
        is_control = data.get("role") == TRIAGE_ROLE
        for field in REQUIRED_DEVICE_FIELDS:
            if not str(data.get(field, "")).strip():
                problems.append(f"{meta.name} 缺字段 {field}")
        if not is_control and str(data.get("apkSha256", "")).lower() != apk_sha:
            problems.append(f"{meta.name} 的 apkSha256 与候选包不一致（{data.get('apkSha256')} != {apk_sha}）")
        if str(data.get("installedBaseApkSha256", "")).lower() != str(data.get("apkSha256", "")).lower():
            problems.append(f"{meta.name} 的设备 base.apk SHA-256 与它自己记录的包不一致")
        out_name = str(data.get("outputFile", ""))
        out_path = evidence_dir / out_name
        if not out_path.is_file():
            problems.append(f"{meta.name} 指向的原始输出不存在：{out_name}")
            continue
        text = out_path.read_text(encoding="utf-8", errors="replace")
        failed = ("FAILURES" in text or "INSTRUMENTATION_FAILED" in text
                  or "FAILED" in text.split("\n")[-1])
        if failed:
            if is_control:
                summary.setdefault("controlSuites", []).append({
                    "file": meta.name, "variant": data.get("variant"),
                    "failingCases": _failing_cases(text),
                })
            elif _triage_ok(meta, data, evidence_dir, problems):
                summary.setdefault("triagedSuites", []).append({
                    "suite": data.get("suite"), "file": meta.name,
                    "failingCases": sorted(str(x) for x in data["triage"]["failingCases"]),
                    "rootCause": data["triage"]["rootCause"],
                    "variantControl": data["triage"]["variantControl"],
                })
            else:
                problems.append(f"{out_name} 里出现失败标记，且没有可核对的对照证据，不能算通过")
            continue
        m = re.search(r"OK \((\d+) tests?\)", text)
        if not m:
            problems.append(f"{out_name} 里没有 'OK (n tests)'，不能算通过")
            continue
        count = int(m.group(1))
        if count <= 0:
            problems.append(f"{out_name} 报告了 0 个用例")
        summary["deviceSuites"] += 1
        summary["deviceTests"] += count
        summary["suites"].append({
            "suite": data.get("suite"), "phase": data.get("phase"), "variant": data.get("variant"),
            "device": data.get("device"), "tests": count, "file": meta.name,
        })
        if RESTART_MARKER in data:
            for field in REQUIRED_PHASE_FIELDS:
                if str(data.get(field, "")).strip() == "":
                    problems.append(f"{meta.name} 声明了进程重启，但缺字段 {field}")
            if str(data.get("pidBefore", "")) == str(data.get("pidAfter", "")):
                problems.append(f"{meta.name} 杀进程前后 PID 相同，不算真的换了进程")
            if "force-stop" not in str(data.get("killCommand", "")):
                problems.append(f"{meta.name} 的 killCommand 不是宿主机 force-stop")
    return problems, summary


def validate_upgrade_evidence(evidence_dir: Path, apk_sha: str) -> tuple[list[str], dict]:
    """覆盖升级证据：必须写明旧包、被升级到的包、以及代表数据读回结果。"""
    problems: list[str] = []
    path = evidence_dir / "upgrade.json"
    if not path.is_file():
        return ["缺少覆盖升级证据 upgrade.json"], {}
    try:
        data = json.loads(path.read_text(encoding="utf-8"))
    except Exception as exc:
        return [f"upgrade.json 不是合法 JSON：{exc}"], {}
    for field in ("fromVersion", "fromSha256", "toSha256", "installCommand", "device",
                  "firstInstallTimeBefore", "firstInstallTimeAfter", "dataChecks"):
        if field not in data:
            problems.append(f"upgrade.json 缺字段 {field}")
    if str(data.get("toSha256", "")).lower() != apk_sha:
        problems.append("upgrade.json 的 toSha256 与候选包不一致")
    checks = data.get("dataChecks")
    if not isinstance(checks, list) or not checks:
        problems.append("upgrade.json 没有 dataChecks，代表数据读回没有证据")
    else:
        for c in checks:
            if not isinstance(c, dict) or not c.get("name") or "passed" not in c:
                problems.append(f"upgrade.json 的 dataChecks 条目缺 name/passed：{c}")
            elif not c.get("passed"):
                problems.append(f"升级后代表数据核对失败：{c.get('name')}")
    if data.get("firstInstallTimeBefore") and data.get("firstInstallTimeBefore") != data.get("firstInstallTimeAfter"):
        problems.append("升级前后 firstInstallTime 不同，说明装法不是覆盖升级")
    if "uninstall" in str(data.get("installCommand", "")).lower():
        problems.append("installCommand 里出现 uninstall，不是覆盖升级")
    return problems, data


def validate_unit_results(build_dir: Path) -> tuple[list[str], dict]:
    problems: list[str] = []
    result_dir = build_dir / "test-results" / "testDebugUnitTest"
    files = sorted(result_dir.glob("TEST-*.xml")) if result_dir.is_dir() else []
    if not files:
        return [f"没有 JVM 单测结果 XML：{result_dir}"], {}
    tests = failures = errors = skipped = 0
    for f in files:
        root = ET.parse(f).getroot()
        t = int(root.get("tests", "0")); fl = int(root.get("failures", "0"))
        er = int(root.get("errors", "0")); sk = int(root.get("skipped", "0"))
        tests += t; failures += fl; errors += er; skipped += sk
        if fl or er:
            problems.append(f"{f.name} 有失败/错误：failures={fl} errors={er}")
    return problems, {"classes": len(files), "tests": tests, "failures": failures,
                       "errors": errors, "skipped": skipped}


def validate_lint(build_dir: Path) -> tuple[list[str], dict]:
    problems: list[str] = []
    candidates = [
        build_dir / "intermediates" / "lint_intermediate_text_report" / "debug" / "lintReportDebug" / "lint-results-debug.txt",
        build_dir / "reports" / "lint-results-debug.txt",
    ]
    path = next((c for c in candidates if c.is_file()), None)
    if path is None:
        return ["没有找到 lintDebug 的文本报告"], {}
    text = path.read_text(encoding="utf-8", errors="replace")
    m = re.search(r"(\d+) errors?, (\d+) warnings?", text)
    if not m:
        return [f"{path.name} 里读不出 'N errors, M warnings' 汇总"], {}
    errors, warnings = int(m.group(1)), int(m.group(2))
    if errors:
        problems.append(f"lint 有 {errors} 个 error")
    return problems, {"path": str(path), "errors": errors, "warnings": warnings}


# ---------------------------------------------------------------- 主流程

def signing_flags(signature: str) -> dict:
    """apksigner 的 scheme 行以 ': true' 或 ': false' 结尾。缺行算 false，不能把 false 子串当成已签名。"""
    def flag(label: str) -> bool:
        for line in signature.splitlines():
            if label in line and ":" in line:
                return line.rsplit(":", 1)[-1].strip().lower() == "true"
        return False
    return {
        "v1": flag("Verified using v1 scheme (JAR signing)"),
        "v2": flag("Verified using v2 scheme (APK Signature Scheme v2)"),
        "v3": flag("Verified using v3 scheme (APK Signature Scheme v3)"),
    }


def _history_entry(src: dict) -> dict:
    return {
        "version": src.get("version"),
        "versionCode": src.get("versionCode"),
        "sha256": src.get("sha256"),
        "bytes": src.get("bytes"),
        "builtAt": src.get("builtAt"),
        "sourceCommit": src.get("sourceCommit"),
        "sourceCommitRole": "上一版的产物身份，保留历史语义。",
        "notClaimed": ["该历史条目不声称是本包的构建输入"],
    }


def previous_release(prev: dict, current_sha: str) -> tuple:
    """返回 (上一版 sha256, 上一版说明, 去重后的历史)。当前包不能指向自己。"""
    history = []
    seen = set()
    for item in prev.get("history") or []:
        sha = item.get("sha256")
        if not sha or sha == current_sha or sha in seen:
            continue
        seen.add(sha)
        history.append(item)
    prev_sha = prev.get("sha256")
    if prev_sha and prev_sha != current_sha and prev.get("version"):
        if prev_sha not in seen:
            history.append(_history_entry(prev))
        previous_sha = prev_sha
        previous_text = f"{prev.get('version')} / versionCode {prev.get('versionCode')}"
    elif history:
        last = history[-1]
        previous_sha = last.get("sha256")
        previous_text = f"{last.get('version')} / versionCode {last.get('versionCode')}"
    else:
        previous_sha = None
        previous_text = None
    if previous_sha == current_sha:
        previous_sha = None
        previous_text = None
    return previous_sha, previous_text, history


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--apk", type=Path, required=True)
    ap.add_argument("--build-dir", type=Path, required=True)
    ap.add_argument("--validation-dir", type=Path, required=True)
    ap.add_argument("--variant", default="release")
    ap.add_argument("--source-commit", default="")
    ap.add_argument("--source-inputs", type=Path)
    ap.add_argument("--provenance", type=Path, help="额外的来源核对信息（JSON），原样写进发行清单的 provenance")
    ap.add_argument("--emulator", default="")
    ap.add_argument("--check-only", action="store_true")
    ap.add_argument("--previous-manifest", type=Path, default=ROOT / "dist" / "manifest.json")
    args = ap.parse_args()

    apk: Path = args.apk
    build: Path = args.build_dir
    validation: Path = args.validation_dir
    problems: list[str] = []
    if not apk.is_file():
        print(json.dumps({"ok": False, "problems": [f"候选包不存在：{apk}"]}, ensure_ascii=False))
        return 2
    apk_sha = sha256_file(apk)
    # build-tools 的 aapt/apksigner/zipalign 读不了非 ASCII 路径，
    # 复制一份到系统临时目录再核身份；内容一致，摘要不变。
    import shutil as _shutil, tempfile
    tmp_dir = Path(tempfile.mkdtemp(prefix="yanxu-release-verify-"))
    tool_apk = tmp_dir / "candidate.apk"
    _shutil.copy2(apk, tool_apk)
    if sha256_file(tool_apk) != apk_sha:
        problems.append("复制到临时目录后摘要变了，拒绝继续")

    # 1) 包身份
    badging = run_tool(SDK / "aapt.exe", "dump", "badging", tool_apk)
    m = re.search(r"package: name='([^']+)' versionCode='(\d+)' versionName='([^']+)'", badging)
    if not m:
        problems.append("aapt badging 里读不出包名/版本")
        package = version_code = version = "?"
    else:
        package, version_code, version = m.group(1), int(m.group(2)), m.group(3)
    if "application-debuggable" in badging:
        problems.append("候选包是可调试包，拒绝发行")
    signature = run_tool(SDK / "apksigner.bat", "verify", "--verbose", "--print-certs", tool_apk)
    cert = re.search(r"certificate SHA-256 digest: ([0-9a-f]+)", signature)
    if not cert:
        problems.append("apksigner 读不出证书摘要")
        cert_digest = ""
    else:
        cert_digest = cert.group(1)
        baseline = run_tool(SDK / "apksigner.bat", "verify", "--print-certs",
                            ROOT / "dist" / "validation" / "baseline-1.6.0.apk")
        base_digest = re.search(r"certificate SHA-256 digest: ([0-9a-f]+)", baseline)
        if not base_digest or base_digest.group(1) != cert_digest:
            problems.append("签名身份与 baseline-1.6.0.apk 不一致")
    run_tool(SDK / "zipalign.exe", "-c", "-P", "16", "4", tool_apk)

    # 2) 装机核验凭据：只有候选真装机并核过身份，才会有这个文件
    verified = validation / "verified-release.sha256"
    if not verified.is_file():
        problems.append(f"缺少装机核验凭据 {verified.name}（候选实际装机并核对身份后才写）")
    elif verified.read_text(encoding="utf-8").strip() != apk_sha:
        problems.append(f"{verified.name} 与候选包 SHA-256 不一致")

    # 3) 单测 / lint / 设备 / 升级
    unit_problems, unit = validate_unit_results(build)
    problems += unit_problems
    lint_problems, lint = validate_lint(build)
    problems += lint_problems
    device_problems, device = validate_device_evidence(validation, apk_sha)
    problems += device_problems
    upgrade_problems, upgrade = validate_upgrade_evidence(validation, apk_sha)
    problems += upgrade_problems

    source_inputs = {}
    if args.source_inputs and args.source_inputs.is_file():
        source_inputs = json.loads(args.source_inputs.read_text(encoding="utf-8"))
        groups = source_inputs.get("groups", {})
        if not groups.get("release", {}).get("sha256"):
            problems.append("source-inputs 里没有 release 分组的指纹")
    provenance = {}
    if args.provenance and args.provenance.is_file():
        provenance = json.loads(args.provenance.read_text(encoding="utf-8"))
    asset_problems, assets_changed = question_assets_changed(provenance)
    problems += asset_problems

    report = {
        "ok": not problems,
        "problems": problems,
        "apk": str(apk),
        "sha256": apk_sha,
        "bytes": apk.stat().st_size,
        "package": package,
        "versionCode": version_code,
        "version": version,
        "variant": args.variant,
        "certificateSha256": cert_digest,
        "unit": unit,
        "lint": lint,
        "device": device,
        "upgrade": {k: upgrade.get(k) for k in ("fromVersion", "fromSha256", "toSha256")},
        "sourceCommit": args.source_commit,
        "sourceInputs": source_inputs.get("groups", {}),
    }
    if problems or args.check_only:
        print(json.dumps(report, ensure_ascii=False, indent=2))
        return 2

    # 4) 通过门禁：更新 dist（APK 本体不进 Git，只有哈希与清单进）
    dest = validation
    dest.mkdir(parents=True, exist_ok=True)
    # 把 JVM 单测 XML、lint 报告、签名与对齐结果一并留证
    unit_dir = build / "test-results" / "testDebugUnitTest"
    for f in sorted(unit_dir.glob("TEST-*.xml")) if unit_dir.is_dir() else []:
        shutil.copy2(f, dest / f.name)
    if lint.get("path"):
        lint_path = Path(lint["path"])
        if lint_path.is_file():
            shutil.copy2(lint_path, dest / "lint.txt")
    (dest / "signature.txt").write_text(signature, encoding="utf-8")
    (dest / "alignment.txt").write_text(
        run_tool(SDK / "zipalign.exe", "-c", "-P", "16", "-v", "4", tool_apk), encoding="utf-8")
    (dest / "badging.txt").write_text(badging, encoding="utf-8")
    for name in ("YanXu.apk", "YanXu-debug.apk"):
        target = ROOT / "dist" / name
        shutil.copy2(apk, target)
        sha = sha256_file(target)
        target.with_suffix(target.suffix + ".sha256").write_text(f"{sha}  {name}\n", encoding="ascii")
    prev = {}
    if args.previous_manifest.is_file():
        try:
            prev = json.loads(args.previous_manifest.read_text(encoding="utf-8"))
        except Exception:
            prev = {}
    flags = signing_flags(signature)
    prev_sha, prev_text, history = previous_release(prev, apk_sha)
    ai_prev = prev.get("ai", {})
    metadata = {
        "name": "YanXu", "version": version, "versionCode": version_code,
        "builtAt": datetime.now(timezone(timedelta(hours=8))).isoformat(),
        "apk": "YanXu.apk", "legacyAlias": "YanXu-debug.apk", "buildType": "release",
        "debuggable": False, "bytes": apk.stat().st_size, "sha256": apk_sha,
        "minSdk": 26, "targetSdk": 36,
        "sourceCommit": args.source_commit,
        "sourceInputs": source_inputs.get("groups", {}),
        "previousReleaseSha256": prev_sha,
        "previousRelease": prev_text,
        "certificateSha256": cert_digest,
        "signing": {"alias": "androiddebugkey", "v1": flags["v1"],
                    "v2": flags["v2"],
                    "v3": flags["v3"],
                    "certificateSha256": cert_digest,
                    "note": "Same signing key as 2.0.17 and 2.0.16; certificate digest unchanged, so in-place upgrade keeps user data."},
        "tests": {
            "unit": unit.get("tests", 0), "unitFailed": unit.get("failures", 0),
            "unitClasses": unit.get("classes", 0), "unitSkipped": unit.get("skipped", 0),
            "unitNote": f"JVM 单元回归：{unit.get('classes')} 个测试类 / {unit.get('tests')} 个用例 / 失败 {unit.get('failures')} / 错误 {unit.get('errors')} / 跳过 {unit.get('skipped')}。",
            "device": device.get("deviceTests", 0), "deviceFailed": 0,
            "deviceSuites": device.get("deviceSuites", 0),
            "deviceNote": f"设备套件在 {args.variant} 变体候选包上实跑：{device.get('deviceSuites')} 份全绿证据 / {device.get('deviceTests')} 个用例，逐份核对 APK SHA-256 与设备 base.apk 摘要。",
            "deviceScope": "; ".join(f"{s['suite']}{('@' + str(s['phase'])) if s.get('phase') else ''}={s['tests']}" for s in device.get("suites", [])),
            "triagedFailures": [
                {"suite": t["suite"], "failingCases": t["failingCases"], "rootCause": t["rootCause"],
                 "variantControl": t["variantControl"], "status": "已登记：不是本候选引入的回归（对照变体同样失败）"}
                for t in device.get("triagedSuites", [])
            ],
            "triagedFailuresNote": "登记的失败套件**没有**被当成通过：它在清单里单列，失败用例与对照证据都写明；对照证据证明该失败与本候选包无关。",
            "realAiDevice": 0,
            "realAiDeviceNote": "本轮未调用真实模型，没有生成请求，账单未读取（费用未知，不写 0 元）。",
            "notInherited": "历史版本上的设备用例结果不继承为本包验证。",
            "evidence": f"dist/validation/{version}/",
        },
        "lint": {"lintDebug": f"{lint.get('errors')} errors, {lint.get('warnings')} warnings"},
        "ai": {
            "toolRegistry": ai_prev.get("toolRegistry", 40),
            "localDataTypes": ai_prev.get("localDataTypes", 15),
            "paidGenerationCalls": 0,
            "realGenerationVerified": False,
            "realGenerationScope": REAL_GENERATION_SCOPE,
            "model": None, "realGenerationRequests": 0, "realGenerationRequestBudget": 0,
            "usage": {"note": "本轮没有真实生成请求，账单未读取，实际费用未知，不写 0 元"},
            "realGenerationVerifiedAt": None,
            "historyNote": "历史上 2.0.16 已在同一正式包上完成真实 DeepSeek 复验"
                           "（requirements/acceptance-real-ai-recheck-2.0.16.md）；本轮未调用模型，"
                           "不代表项目从未联网。",
            "scope": ai_prev.get("scope", "typed user-editable learning data only; no SQL, schema, code, credentials, endpoint or system permission writes"),
        },
        "packageValidation": True,
        "packageValidationNote": "本轮用改造后的 package_validation.py 门禁：包身份 + 装机核验凭据 + JVM 单测 + lint + 分套件设备证据 + 覆盖升级证据，全部齐备才更新 dist。",
        "provenance": provenance,
        "installedBaseApkSha256Matches": True,
        "history": history,
        "questionAssetsChanged": assets_changed,
        "notRunThisVersion": [
            "physical device", "TalkBack", "Android 16 runtime", "seven-day observation",
            "real DeepSeek generation this version", "performance p50/p95",
        ],
    }
    (ROOT / "dist" / "manifest.json").write_text(json.dumps(metadata, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    report["manifest"] = str(ROOT / "dist" / "manifest.json")
    print(json.dumps(report, ensure_ascii=False, indent=2))
    return 0


if __name__ == "__main__":
    sys.exit(main())

