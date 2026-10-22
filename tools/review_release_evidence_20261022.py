"""Read-only release evidence review; never runs the app or reads credentials."""
from __future__ import annotations

import argparse
import hashlib
import json
import re
import xml.etree.ElementTree as ET
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]


def parse_instrumentation(text: str) -> dict:
    failures = sorted(set(
        f"{cls}#{method}" for method, cls in re.findall(
            r"(?:Error in |^\d+\) )([\w$]+)\(([\w.$]+)\)", text, re.M
        )
    ))
    summaries = list(re.finditer(
        r"OK \((\d+) tests?\)|Tests run:\s*(\d+),\s*Failures:\s*(\d+)", text
    ))
    if not summaries:
        return {"complete": False, "tests": None, "failures": None,
                "failedMethods": failures, "contradiction": bool(failures)}
    last = summaries[-1]
    tests = int(last[1] or last[2])
    count = 0 if last[1] else int(last[3])
    return {"complete": True, "tests": tests, "failures": count,
            "failedMethods": failures,
            "contradiction": count > tests or (count == 0 and bool(failures))}


def read_unit_xml(path: Path) -> dict:
    root = ET.fromstring(path.read_bytes())
    suites = [root] if root.tag == "testsuite" else list(root.iter("testsuite"))
    leaves = [suite for suite in suites if not list(suite.iter("testsuite"))[1:]]
    actual = {key: 0 for key in ("tests", "failures", "errors", "skipped")}
    mismatches = []
    for suite in leaves:
        cases = suite.findall("testcase")
        counts = {"tests": len(cases),
                  "failures": sum(case.find("failure") is not None for case in cases),
                  "errors": sum(case.find("error") is not None for case in cases),
                  "skipped": sum(case.find("skipped") is not None for case in cases)}
        for key, count in counts.items():
            actual[key] += count
            if key in suite.attrib and int(suite.attrib[key]) != count:
                mismatches.append(f"{suite.get('name', '')}:{key}")
    return {**actual, "classes": len(leaves), "declaredCountMismatches": mismatches}


def review(manifest_path: Path, apk_path: Path, validation: Path,
           supplemental: list[Path]) -> dict:
    findings = []

    def issue(code, severity, detail):
        findings.append({"code": code, "severity": severity, "detail": detail})

    manifest_bytes = manifest_path.read_bytes()
    manifest = json.loads(manifest_bytes.decode("utf-8-sig"))
    with apk_path.open("rb") as apk_stream:
        apk_digest = hashlib.file_digest(apk_stream, "sha256").hexdigest()
    if apk_digest != str(manifest.get("sha256", "")).lower():
        issue("APK_HASH_MISMATCH", "error", "APK bytes differ from release manifest")
    if manifest.get("bytes") != apk_path.stat().st_size:
        issue("APK_SIZE_MISMATCH", "error", "APK size differs from release manifest")
    if manifest.get("previousReleaseSha256") == apk_digest:
        issue("PREVIOUS_SELF_REFERENCE", "error", "Previous release points to current APK")

    unit_files = sorted(validation.glob("TEST-*.xml"))
    unit = {key: 0 for key in ("classes", "tests", "failures", "errors", "skipped")}
    for path in unit_files:
        try:
            counts = read_unit_xml(path)
        except (ET.ParseError, ValueError) as exc:
            issue("INVALID_UNIT_XML", "error", f"{path.name}: {type(exc).__name__}")
            continue
        for key in unit:
            unit[key] += counts[key]
        if counts["declaredCountMismatches"]:
            issue("UNIT_XML_COUNT_MISMATCH", "error", path.name)
    if not unit_files:
        issue("NO_UNIT_XML", "error", "No original unit test XML found")
    if unit["failures"] or unit["errors"]:
        issue("UNIT_TEST_FAILURES", "error", "Original unit test XML contains failures/errors")
    claims = manifest.get("tests", {})
    for actual, claimed in (("classes", "unitClasses"), ("tests", "unit"),
                            ("failures", "unitFailed"), ("skipped", "unitSkipped")):
        if claims.get(claimed) != unit[actual]:
            issue("UNIT_MANIFEST_MISMATCH", "error", f"{claimed}: manifest={claims.get(claimed)}, actual={unit[actual]}")

    device = []
    referenced_outputs = set()
    for path in sorted(validation.glob("device-*.json")):
        evidence = json.loads(path.read_text(encoding="utf-8-sig"))
        name = evidence.get("outputFile")
        if not isinstance(name, str) or Path(name).is_absolute():
            issue("INVALID_DEVICE_OUTPUT_PATH", "error", path.name)
            continue
        output = (validation / name).resolve()
        if not output.is_relative_to(validation.resolve()):
            issue("INVALID_DEVICE_OUTPUT_PATH", "error", path.name)
            continue
        if output in referenced_outputs:
            issue("DUPLICATED_DEVICE_OUTPUT", "error", path.name)
            continue
        referenced_outputs.add(output)
        if not output.is_file():
            issue("MISSING_DEVICE_OUTPUT", "error", path.name)
            continue
        bound = (evidence.get("variant") == "release"
                 and evidence.get("apkSha256") == apk_digest
                 and evidence.get("installedBaseApkSha256") == apk_digest)
        parsed = parse_instrumentation(output.read_text(encoding="utf-8-sig", errors="replace"))
        if not bound:
            issue("DEVICE_IDENTITY_MISMATCH", "error", path.name)
        if not parsed["complete"] or parsed["contradiction"]:
            issue("INCOMPLETE_OR_CONTRADICTORY_DEVICE_RUN", "error", output.name)
        if parsed["failures"]:
            issue("DECLARED_DEVICE_RUN_FAILED", "error", output.name)
        device.append({"evidence": path.name, "output": output.name,
                       "identityBound": bound, **parsed})
    bound_tests = sum(run["tests"] or 0 for run in device if run["identityBound"])
    if claims.get("device") != bound_tests:
        issue("DEVICE_MANIFEST_MISMATCH", "error", f"manifest={claims.get('device')}, raw={bound_tests}")
    if claims.get("deviceSuites") != len(device):
        issue("DEVICE_BATCH_COUNT_MISMATCH", "error", f"manifest={claims.get('deviceSuites')}, raw={len(device)}")

    supplemental_runs = []
    for path in sorted({p.resolve() for directory in supplemental
                        for p in directory.glob("device-*.txt")}):
        if path in referenced_outputs:
            continue
        parsed = parse_instrumentation(path.read_text(encoding="utf-8-sig", errors="replace"))
        # Separate outputs without independently verified APK binding, even if their title says release.
        if parsed["failures"] or not parsed["complete"] or parsed["contradiction"]:
            supplemental_runs.append({"output": path.name,
                                      "identityBound": False, **parsed})
    if supplemental_runs:
        issue("ADDITIONAL_FAILURES_REQUIRE_TRIAGE", "warning",
              f"{len(supplemental_runs)} additional failed/incomplete logs; do not infer all-app success or count these as confirmed product defects")

    provenance_file = validation / "provenance.json"
    if provenance_file.is_file():
        provenance = json.loads(provenance_file.read_text(encoding="utf-8-sig"))
        if manifest.get("questionAssetsChanged") != provenance.get("questionAssetsChanged"):
            issue("QUESTION_ASSET_PROVENANCE_CONFLICT", "error",
                  "Release manifest and archived provenance disagree on question asset changes")
    source_file = validation / "source-inputs.json"
    if source_file.is_file():
        source = json.loads(source_file.read_text(encoding="utf-8-sig"))
        dirty = source.get("git", {}).get("dirtyProductCount", 0)
        if dirty:
            issue("SOURCE_INPUTS_NOT_COMMIT_ONLY", "warning",
                  f"Build input records {dirty} dirty product paths; commit label alone does not establish byte reproducibility")
    signature_file = validation / "signature.txt"
    if signature_file.is_file():
        signature_text = signature_file.read_text(encoding="utf-8-sig", errors="replace")
        for scheme in ("v1", "v2", "v3"):
            match = re.search(rf"Verified using {scheme} scheme[^\r\n]*:\s*(true|false)", signature_text)
            if match and manifest.get("signing", {}).get(scheme) != (match[1] == "true"):
                issue("SIGNATURE_FLAG_MISMATCH", "error", scheme)

    if manifest_path.read_bytes() != manifest_bytes:
        issue("INPUT_CHANGED_DURING_REVIEW", "error", "Manifest changed during read-only review")
    return {"version": manifest.get("version"), "versionCode": manifest.get("versionCode"),
            "apkSha256": apk_digest, "apkBytes": apk_path.stat().st_size,
            "coverage": {"unitXmlRead": len(unit_files), "unitXmlExpected": claims.get("unitClasses"),
                         "deviceEvidenceRead": len(device), "deviceEvidenceExpected": claims.get("deviceSuites"),
                         "deviceExecutions": bound_tests, "deviceExecutionsExpected": claims.get("device"),
                         "supplementalLogsChecked": sum(len(list(d.glob('device-*.txt'))) for d in supplemental)},
            "unitActual": unit, "deviceRuns": device,
            "supplementalUnboundFailures": supplemental_runs, "findings": findings,
            "errors": sum(f["severity"] == "error" for f in findings),
            "warnings": sum(f["severity"] == "warning" for f in findings),
            "scope": "Read-only evidence consistency review; no new app execution, no academic validation, no overall quality score"}


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--manifest", type=Path, default=ROOT / "dist/manifest.json")
    parser.add_argument("--apk", type=Path, default=ROOT / "dist/YanXu.apk")
    parser.add_argument("--validation", type=Path)
    parser.add_argument("--supplemental", type=Path, action="append", default=[])
    parser.add_argument("--output", type=Path, required=True)
    args = parser.parse_args()
    if not args.output.resolve().is_relative_to((ROOT / "build").resolve()):
        parser.error("Raw review output must stay under repository build/")
    version = json.loads(args.manifest.read_text(encoding="utf-8-sig"))["version"]
    result = review(args.manifest, args.apk, args.validation or ROOT / "dist/validation" / version, args.supplemental)
    args.output.parent.mkdir(parents=True, exist_ok=True)
    args.output.write_text(json.dumps(result, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(json.dumps({"version": result["version"], "coverage": result["coverage"],
                      "errors": result["errors"], "warnings": result["warnings"],
                      "codes": [f["code"] for f in result["findings"]]}, ensure_ascii=False))
    return 1 if result["errors"] else 0


if __name__ == "__main__":
    raise SystemExit(main())
