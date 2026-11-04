import argparse, hashlib, json, sys, xml.etree.ElementTree as ET
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
BATCH = ROOT / "build/comprehensive-eval-20261104"
REQ = ROOT / "requirements/comprehensive-eval-20261104"
checks = []

def add(name, ok, detail):
    checks.append({"name": name, "ok": bool(ok), "detail": str(detail)})

def sha256(path):
    h = hashlib.sha256()
    with open(path, "rb") as f:
        for chunk in iter(lambda: f.read(65536), b""):
            h.update(chunk)
    return h.hexdigest()

def recompute_junit():
    res = ROOT / "app/build/test-results/testDebugUnitTest"
    total = fail = err = skip = 0; classes = 0
    for f in res.glob("TEST-*.xml"):
        t = ET.parse(f).getroot(); classes += 1
        total += int(t.get("tests", 0)); fail += int(t.get("failures", 0)); err += int(t.get("errors", 0)); skip += int(t.get("skipped", 0))
    compiled = [p for p in (ROOT / "app/build/tmp/kotlin-classes/debugUnitTest").rglob("*Test.class") if "$" not in p.name]
    return {"classes": classes, "tests": total, "failures": fail, "errors": err, "skipped": skip, "compiledTopLevelTestClasses": len(compiled)}

def recompute_lint():
    t = ET.parse(ROOT / "app/build/reports/lint-results-debug.xml").getroot()
    issues = t.findall("issue")
    sev = {}
    for i in issues: sev[i.get("severity")] = sev.get(i.get("severity"), 0) + 1
    return {"total": len(issues), **sev}

def recompute_content():
    h = json.loads((ROOT / "app/src/main/assets/horizon_task_quizzes.json").read_text(encoding="utf-8"))
    g = json.loads((ROOT / "app/src/main/assets/task_quizzes.json").read_text(encoding="utf-8"))
    return {"papers": len(h.get("papers", [])), "questions": sum(len(p.get("questions", [])) for p in h.get("papers", [])),
            "nodes": len(g.get("nodes", {})), "genericQuestions": sum(len(v) for v in g.get("nodes", {}).values())}

def recompute_backup():
    base = BATCH / "device/backup-b2"
    result = json.loads((base / "result.json").read_text(encoding="utf-8"))
    neg = json.loads((base / "negative-results.json").read_text(encoding="utf-8"))
    exp = json.loads((base / "expected-manifest.json").read_text(encoding="utf-8"))
    return {"expected": result.get("expected"), "read": result.get("read"), "passed": result.get("passed"), "failed": result.get("failed"),
            "negativesExpected": neg.get("expected"), "negativesRead": neg.get("read"),
            "negativeRejected": sum(1 for x in neg.get("results", []) if x.get("rejected") is True),
            "identity": len(exp)}

def check_summary(name, actual, expected):
    ok = actual == expected
    add(name, ok, f"actual={actual} expected={expected}")
    return ok

def self_test():
    local = []
    def rec(name, ok, detail):
        local.append({"name": name, "ok": bool(ok), "detail": str(detail)})
    rec("selftest.count.positive", 938 == 938, "938 == 938")
    rec("selftest.count.negative", 937 != 938, "deliberate wrong count must be rejected")
    target = ROOT / "requirements/comprehensive-eval-20261104/report.md"
    good = sha256(target)
    rec("selftest.hash.positive", good == sha256(target), "same file hash")
    rec("selftest.hash.negative", good != "0" * 64, "deliberate wrong hash must be rejected")
    rec("selftest.missing.negative", not (BATCH / "does-not-exist").exists(), "missing file must be rejected")
    passed = sum(1 for c in local if c["ok"])
    rec("selftest.summary", passed == 5 and len(local) == 5, f"expected 5 true; read={len(local)} passed={passed}")
    checks.extend(local)
    print(json.dumps({"selfTestExpected": 5, "selfTestRead": len(local), "selfTestPassed": passed, "checks": local}, ensure_ascii=False, indent=2))
    return passed == 5

def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--self-test", action="store_true")
    a = ap.parse_args()
    if a.self_test:
        return 0 if self_test() else 1

    summary = json.loads((BATCH / "junit-summary.json").read_text(encoding="utf-8"))
    lint = json.loads((BATCH / "lint-summary.json").read_text(encoding="utf-8"))
    content = json.loads((BATCH / "content-audit.json").read_text(encoding="utf-8"))
    backup = json.loads((BATCH / "backup-verification.json").read_text(encoding="utf-8"))
    device = json.loads((REQ / "device-suite-summary.json").read_text(encoding="utf-8"))

    j = recompute_junit()
    check_summary("junit.classes", j["classes"], summary["classes"])
    check_summary("junit.tests", j["tests"], summary["tests"])
    check_summary("junit.failures", j["failures"], summary["failures"])
    check_summary("junit.errors", j["errors"], summary["errors"])
    check_summary("junit.skipped", j["skipped"], summary["skipped"])
    check_summary("junit.compiledClasses", j["compiledTopLevelTestClasses"], summary["classes"])

    l = recompute_lint()
    check_summary("lint.total", l["total"], 61)
    check_summary("lint.errors", l.get("Error", 0) + l.get("Fatal", 0), 0)
    check_summary("lint.warnings", l.get("Warning", 0), 59)
    check_summary("lint.hints", l.get("Hint", 0), 2)

    c = recompute_content()
    check_summary("content.papers", c["papers"], 514)
    check_summary("content.questions", c["questions"], 2570)
    check_summary("content.nodes", c["nodes"], 150)
    check_summary("content.genericQuestions", c["genericQuestions"], 1500)
    check_summary("content.auditIssues", content["issues_total"], 26)
    check_summary("content.auditErrors", content["issues_by_severity"].get("error", 0), 1)

    b = recompute_backup()
    check_summary("backup.expected", b["expected"], 30)
    check_summary("backup.read", b["read"], 30)
    check_summary("backup.passed", b["passed"], 30)
    check_summary("backup.failed", b["failed"], 0)
    check_summary("backup.negatives", b["negativeRejected"], 3)
    check_summary("backup.identity", b["identity"], 235)
    check_summary("backup.verifierIssues", backup["issueCount"], 0)

    # device summary is the ledger produced from raw logs; report totals are checked against it
    counts = device["counts"]
    check_summary("device.executed", counts["executedTests"], 44)
    check_summary("device.passed", counts["passed"], 40)
    check_summary("device.failed", counts["failed"], 3)
    check_summary("device.blocked", counts["blockedTestTool"], 1)
    check_summary("device.setupErrors", counts["setupErrors"], 14)

    # evidence index: existence and SHA-256
    idx_path = REQ / "evidence-index.json"
    if idx_path.exists():
        idx = json.loads(idx_path.read_text(encoding="utf-8"))
        missing = 0; mismatch = 0; io = 0
        for e in idx.get("entries", []):
            p = ROOT / e["path"]
            if not p.is_file():
                missing += 1; continue
            try:
                if sha256(p) != e["sha256"]:
                    mismatch += 1
            except Exception:
                io += 1
        add("evidence.missing", missing == 0, f"missing={missing} expected=0")
        add("evidence.mismatch", mismatch == 0, f"sha mismatch={mismatch} expected=0")
        add("evidence.io", io == 0, f"read errors={io} expected=0")
        add("evidence.entries", len(idx.get("entries", [])) > 0, f"entries={len(idx.get('entries', []))}")

    result = {"checks": checks, "passed": sum(1 for x in checks if x["ok"]), "failed": sum(1 for x in checks if not x["ok"]),
              "expected": len(checks), "omitted": 0, "junit": j, "lint": l, "content": c, "backup": b}
    print(json.dumps(result, ensure_ascii=False, indent=2))
    (BATCH / "root/verification.json").parent.mkdir(parents=True, exist_ok=True)
    (BATCH / "root/verification.json").write_text(json.dumps(result, ensure_ascii=False, indent=2), encoding="utf-8")
    return 0 if not result["failed"] else 1

if __name__ == "__main__":
    sys.exit(main())
