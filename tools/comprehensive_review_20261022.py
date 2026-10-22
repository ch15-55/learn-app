"""Read-only APK inventory and independently reproducible test-result summary."""
import argparse
import hashlib
import json
from pathlib import Path
import subprocess
import re
import time
import xml.etree.ElementTree as ET
import zipfile

ROOT = Path(__file__).resolve().parents[1]


def sha(data):
    return hashlib.sha256(data).hexdigest()


def validate_questions(questions, expected):
    issues = []
    if len(questions) != expected:
        issues.append({"kind": "count", "expected": expected, "actual": len(questions)})
    ids = set()
    for q in questions:
        qid = q.get("id")
        if not qid or qid in ids:
            issues.append({"id": qid, "kind": "duplicate-or-empty-id"})
        ids.add(qid)
        options, answers = q.get("options", []), q.get("answers", [])
        if len(options) != 4 or len({str(x).strip() for x in options}) != 4:
            issues.append({"id": qid, "kind": "invalid-options"})
        if not answers or len(set(answers)) != len(answers) or any(
            type(x) is not int or x < 0 or x >= len(options) for x in answers
        ):
            issues.append({"id": qid, "kind": "invalid-answer-indices"})
        if "difficulty" in q and q["difficulty"] < 2:
            issues.append({"id": qid, "kind": "below-declared-medium-floor"})
    return issues


def selftest():
    q = {"id": "sample", "options": ["one", "two", "three", "four"], "answers": [0], "difficulty": 2}
    assert validate_questions([q], 1) == []
    broken = dict(q, answers=[9])
    assert any(x["kind"] == "invalid-answer-indices" for x in validate_questions([broken], 1))
    assert any(x["kind"] == "count" for x in validate_questions([], 1))
    assert any(x["kind"] == "duplicate-or-empty-id" for x in validate_questions([q, q], 2))
    no_difficulty = dict(q)
    del no_difficulty["difficulty"]
    assert validate_questions([no_difficulty], 1) == []
    assert parse_device("INSTRUMENTATION_STATUS_CODE: 0\nOK (1 test)\n")["complete"]
    assert not parse_device("INSTRUMENTATION_STATUS_CODE: -2\nFAILURES!!!\n")["complete"]
    positive = "INSTRUMENTATION_STATUS: class=C\nINSTRUMENTATION_STATUS: test=t\nINSTRUMENTATION_STATUS_CODE: 0\n"
    assert parse_cases(positive) == {"C#t": "passed"}
    assert parse_cases(positive.replace("CODE: 0", "CODE: -2")) == {"C#t": "failed"}
    print(json.dumps({"selftestExpected": 9, "selftestExecuted": 9, "passed": 9}))


def inventory():
    apk = ROOT / "dist/YanXu.apk"
    manifest = json.loads((ROOT / "dist/manifest.json").read_text(encoding="utf-8"))
    result = {
        "head": subprocess.check_output(["git", "rev-parse", "HEAD"], cwd=ROOT, text=True).strip(),
        "apk": {"version": manifest["version"], "code": manifest["versionCode"], "bytes": apk.stat().st_size,
                "sha256": sha(apk.read_bytes()), "sourceCommit": manifest.get("sourceCommit")},
        "manifestIssues": [], "assets": {}, "sourceComparisons": [],
    }
    if result["apk"]["sha256"] != manifest.get("sha256"):
        result["manifestIssues"].append("apk-sha-mismatch")
    if result["apk"]["bytes"] != manifest.get("bytes"):
        result["manifestIssues"].append("apk-size-mismatch")
    if manifest.get("previousReleaseSha256") == manifest.get("sha256"):
        result["manifestIssues"].append("previous-release-points-to-itself")
    with zipfile.ZipFile(apk) as z:
        for filename, container, expected in [
            ("task_quizzes.json", "nodes", 10), ("horizon_task_quizzes.json", "papers", 5)
        ]:
            content = z.read("assets/" + filename)
            data = json.loads(content)
            groups = data[container]
            entries = list(groups.items()) if isinstance(groups, dict) else [
                (p.get("unitId", p.get("id", str(i))), p) for i, p in enumerate(groups)
            ]
            issues, count, missing_difficulty, question_map = [], 0, 0, {}
            for groupid, group in entries:
                questions = group if isinstance(group, list) else group.get("questions", [])
                count += len(questions)
                missing_difficulty += sum("difficulty" not in q for q in questions)
                issues += [dict(x, group=groupid) for x in validate_questions(questions, expected)]
                for q in questions:
                    question_map[q.get("id")] = q
            item = {"groupsExpected": len(entries), "groupsRead": len(entries), "questionsRead": count,
                    "bytes": len(content), "sha256": sha(content), "issues": issues,
                    "questionsWithoutDifficultyField": missing_difficulty,
                    "workspaceAssetMatchesApk": sha((ROOT / "app/src/main/assets" / filename).read_bytes()) == sha(content)}
            result["assets"][filename] = item
            if filename == "task_quizzes.json":
                for node in ["cs-128", "math-051", "math-016"]:
                    candidates = list((ROOT / "drafts/quiz-rework").glob("*/" + node + ".json"))
                    if not candidates:
                        continue
                    draft = json.loads(candidates[0].read_text(encoding="utf-8-sig"))
                    for q in draft.get("questions", []):
                        old = question_map.get(q.get("id"))
                        if old:
                            result["sourceComparisons"].append({"id": q["id"], "source": candidates[0].relative_to(ROOT).as_posix(),
                                "sameContent": sha(json.dumps(old, sort_keys=True, ensure_ascii=False).encode()) == sha(json.dumps(q, sort_keys=True, ensure_ascii=False).encode()),
                                "apkAnswers": old.get("answers"), "workspaceDraftAnswers": q.get("answers"),
                                "note": "Active draft snapshot; a differing key alone does not establish academic correctness."})
    source_files = sorted(p for p in (ROOT / "app/src/main").rglob("*") if p.is_file())
    source_files += [ROOT / p for p in ["build.gradle.kts", "app/build.gradle.kts", "gradle.properties", "gradle/libs.versions.toml"]]
    digests = {p.relative_to(ROOT).as_posix(): sha(p.read_bytes()) for p in source_files if p.exists()}
    result["workspaceInputs"] = {"files": len(digests), "digests": digests}
    return result


def summarize_xml(folder):
    paths = sorted(Path(folder).glob("TEST-*.xml"))
    suites = []
    for p in paths:
        root = ET.parse(p).getroot()
        suites.append({"name": root.get("name"), "tests": int(root.get("tests", 0)),
                       "failures": int(root.get("failures", 0)), "errors": int(root.get("errors", 0)),
                       "skipped": int(root.get("skipped", 0)), "sha256": sha(p.read_bytes())})
    return {"xmlFilesRead": len(paths), "suites": suites,
            "totals": {k: sum(x[k] for x in suites) for k in ["tests", "failures", "errors", "skipped"]}}


def parse_device(raw):
    codes = [int(x) for x in re.findall(r"^INSTRUMENTATION_STATUS_CODE: (-?\d+)", raw, re.M)]
    ok = re.search(r"OK \((\d+) tests?\)", raw)
    return {"passed": codes.count(0), "failed": codes.count(-2) + codes.count(-1),
            "skipped": codes.count(-3) + codes.count(-4), "started": codes.count(1),
            "okTests": int(ok[1]) if ok else None,
            "complete": bool(ok) and "FAILURES!!!" not in raw and "Process crashed" not in raw}


def parse_cases(raw):
    cases = {}
    offset = 0
    for match in re.finditer(r"^INSTRUMENTATION_STATUS_CODE: (-?\d+)", raw, re.M):
        block = raw[offset:match.start()]
        fields = dict(re.findall(r"^INSTRUMENTATION_STATUS: (class|test)=([^\r\n]+)", block, re.M))
        if "class" in fields and "test" in fields:
            code = int(match[1])
            status = {1: "incomplete", 0: "passed", -1: "failed", -2: "failed", -3: "skipped", -4: "skipped"}.get(code, "unknown")
            cases[fields["class"] + "#" + fields["test"]] = status
        offset = match.end()
    return cases


def summarize_device_folder(folder):
    base = Path(folder)
    files = list(base.glob("device*/*.txt")) + [p for p in base.glob("reboot-*.txt")]
    files.sort(key=lambda p: p.stat().st_mtime_ns)
    cases, runs = {}, []
    for path in files:
        raw = path.read_text(encoding="utf-8-sig", errors="replace")
        found = parse_cases(raw)
        if not found:
            continue
        runs.append({"path": path.relative_to(base).as_posix(), "sha256": sha(path.read_bytes()),
                     "cases": len(found), **parse_device(raw)})
        for key, status in found.items():
            cases.setdefault(key, []).append({"status": status, "evidence": path.relative_to(base).as_posix()})
    latest = {key: attempts[-1]["status"] for key, attempts in cases.items()}
    return {"evidenceFilesRead": len(runs), "uniqueCases": len(cases),
            "latestOutcomes": {status: list(latest.values()).count(status) for status in ["passed", "failed", "skipped", "incomplete", "unknown"]},
            "cases": cases, "runs": runs,
            "note": "Latest attempts are reported separately; all earlier failures remain visible and duplicates are not added to unique coverage."}


def run_device(device, classfile, timeout, label):
    adb = "F:/android-toolchain/sdk/platform-tools/adb.exe"
    if not re.fullmatch(r"[a-zA-Z0-9-]+", label):
        raise ValueError("Invalid run label")
    outdir = ROOT / "build/comprehensive-20261022" / label
    outdir.mkdir(parents=True, exist_ok=True)
    expected = sha((ROOT / "dist/YanXu.apk").read_bytes())
    def shell(*args):
        return subprocess.check_output([adb, "-s", device, "shell", *args], text=True, encoding="utf-8", errors="replace").strip()
    avd = shell("getprop", "ro.boot.qemu.avd_name")
    if avd != "yanxu-comprehensive-20261022":
        raise RuntimeError("Refusing to run destructive tests on an unowned AVD")
    def installed_sha():
        location = shell("pm", "path", "cn.yanxu.study").split("package:", 1)[1].strip()
        return shell("sha256sum", location).split()[0]
    results = []
    for class_name in Path(classfile).read_text(encoding="utf-8-sig").splitlines():
        class_name = class_name.strip()
        if not class_name:
            continue
        before = installed_sha()
        if before != expected:
            raise RuntimeError("Installed package identity changed")
        started = time.monotonic()
        timed_out = False
        try:
            proc = subprocess.run([adb, "-s", device, "shell", "am", "instrument", "-w", "-r",
                "-e", "ownedAvd", avd, "-e", "class", class_name,
                "cn.yanxu.study.test/androidx.test.runner.AndroidJUnitRunner"],
                stdout=subprocess.PIPE, stderr=subprocess.STDOUT, timeout=timeout)
            raw = proc.stdout.decode("utf-8", errors="replace")
        except subprocess.TimeoutExpired as exc:
            raw = (exc.output or b"").decode("utf-8", errors="replace") + "\nHOST_TIMEOUT\n"
            timed_out = True
            shell("am", "force-stop", "cn.yanxu.study")
        after = installed_sha()
        parsed = parse_device(raw)
        item = dict(parsed, suite=class_name, seconds=round(time.monotonic() - started, 2),
                    apkBefore=before, apkAfter=after, apkExpected=expected, timedOut=timed_out)
        item["complete"] = item["complete"] and before == after and not timed_out
        basename = class_name.rsplit(".", 1)[-1].replace("#", "--")
        (outdir / (basename + ".txt")).write_text(raw, encoding="utf-8")
        results.append(item)
        (outdir / "summary.json").write_text(json.dumps(results, ensure_ascii=False, indent=2), encoding="utf-8")
        print(json.dumps(item, ensure_ascii=False), flush=True)
    return results


def prepare_junit():
    """Repair Unicode classpath transport, without skipping any JUnit assertion."""
    base = ROOT / "build/comprehensive-20261022"
    base.mkdir(parents=True, exist_ok=True)
    runner = "import org.junit.runner.*;\r\nimport org.junit.runner.notification.*;\r\nimport java.nio.file.*;\r\nimport java.nio.charset.StandardCharsets;\r\nimport java.util.*;\r\npublic class AuditJUnitRunner {\r\n  static String esc(String s) { return s.replace(\"&\",\"&amp;\").replace(\"<\",\"&lt;\").replace(\">\",\"&gt;\").replace(\"\\\"\",\"&quot;\"); }\r\n  static Result run(String name, Path out) throws Exception {\r\n    JUnitCore core = new JUnitCore();\r\n    StringBuilder cases = new StringBuilder();\r\n    core.addListener(new RunListener() {\r\n      public void testStarted(Description d) { cases.append(\"<testcase name=\\\"\").append(esc(d.getMethodName())).append(\"\\\" classname=\\\"\").append(esc(d.getClassName())).append(\"\\\">\"); }\r\n      public void testFailure(Failure f) { cases.append(\"<failure message=\\\"\").append(esc(f.getMessage()==null?\"\":f.getMessage())).append(\"\\\">\").append(esc(f.getTrace())).append(\"</failure>\"); }\r\n      public void testFinished(Description d) { cases.append(\"</testcase>\"); }\r\n      public void testIgnored(Description d) { cases.append(\"<testcase name=\\\"\").append(esc(d.getMethodName())).append(\"\\\"><skipped/></testcase>\"); }\r\n    });\r\n    Result r=core.run(Class.forName(name));\r\n    String xml=\"<?xml version=\\\"1.0\\\" encoding=\\\"UTF-8\\\"?><testsuite name=\\\"\"+esc(name)+\"\\\" tests=\\\"\"+r.getRunCount()+\"\\\" failures=\\\"\"+r.getFailureCount()+\"\\\" errors=\\\"0\\\" skipped=\\\"\"+r.getIgnoreCount()+\"\\\">\"+cases+\"</testsuite>\";\r\n    Files.writeString(out.resolve(\"TEST-\"+name+\".xml\"),xml,StandardCharsets.UTF_8);\r\n    System.out.println(name+\" tests=\"+r.getRunCount()+\" failures=\"+r.getFailureCount()+\" ignored=\"+r.getIgnoreCount());\r\n    return r;\r\n  }\r\n  public static void main(String[] args) throws Exception {\r\n    Path out=Paths.get(args[1]);Files.createDirectories(out);\r\n    if(args[0].equals(\"--selftest\")) {\r\n      if(!run(\"AuditRunnerPass\",out).wasSuccessful()) throw new AssertionError(\"positive failed\");\r\n      if(run(\"AuditRunnerFail\",out).wasSuccessful()) throw new AssertionError(\"negative was not rejected\");\r\n      System.out.println(\"RUNNER_SELFTEST expected=2 executed=2 passed=2\");return;\r\n    }\r\n    int total=0,failed=0,classes=0;\r\n    for(String name:Files.readAllLines(Paths.get(args[0]),StandardCharsets.UTF_8)) {\r\n      if(name.isBlank()) continue;\r\n      Result r=run(name.trim(),out);total+=r.getRunCount();failed+=r.getFailureCount();classes++;\r\n    }\r\n    System.out.println(\"TOTAL classes=\"+classes+\" tests=\"+total+\" failures=\"+failed);\r\n    if(failed>0) System.exit(1);\r\n  }\r\n}\r\n\r\n"
    (base / "AuditJUnitRunner.java").write_text(runner, encoding="utf-8")
    (base / "AuditRunnerPass.java").write_text(
        'import org.junit.Test; public class AuditRunnerPass { @Test public void positive() { org.junit.Assert.assertTrue(true); } }',
        encoding="utf-8")
    (base / "AuditRunnerFail.java").write_text(
        'import org.junit.Test; public class AuditRunnerFail { @Test public void negative() { org.junit.Assert.assertTrue("intentional selftest failure",false); } }',
        encoding="utf-8")
    init = '''gradle.projectsEvaluated {
    val app = rootProject.project(":app")
    app.tasks.register("auditClasspath20261022") {
        doLast {
            val t = app.tasks.getByName("testReleaseUnitTest") as org.gradle.api.tasks.testing.Test
            rootProject.file("build/comprehensive-20261022/unit-classpath.txt").writeText(t.classpath.files.joinToString("\\n") { it.absolutePath }, Charsets.UTF_8)
        }
    }
}
'''
    (base / "classpath.init.gradle.kts").write_text(init, encoding="utf-8")
    cpfile = base / "unit-classpath.txt"
    if not cpfile.exists():
        print(json.dumps({"runnerSourcesGenerated": 3, "next": "Run Gradle :app:auditClasspath20261022 with the generated init script, then rerun --prepare-junit"}))
        return
    paths = [Path(p) for p in cpfile.read_text(encoding="utf-8-sig").splitlines()]
    line = "Class-Path: " + " ".join(p.resolve().as_uri() + ("/" if p.is_dir() else "") for p in paths)
    folded = "\r\n ".join(line[i:i+70] for i in range(0, len(line), 70))
    with zipfile.ZipFile(base / "unit-classpath.jar", "w") as z:
        z.writestr("META-INF/MANIFEST.MF", "Manifest-Version: 1.0\r\n" + folded + "\r\n\r\n")
    classes = sorted(ET.parse(p).getroot().get("name") for p in
                     (base / "gradle-output/app/test-results/testReleaseUnitTest").glob("TEST-*.xml"))
    (base / "unit-classes.txt").write_text("\n".join(classes), encoding="utf-8")
    print(json.dumps({"runnerSourcesGenerated": 3, "classpathEntries": len(paths), "scheduledClasses": len(classes)}))


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--selftest", action="store_true")
    parser.add_argument("--xml")
    parser.add_argument("--out")
    parser.add_argument("--device")
    parser.add_argument("--classes-file")
    parser.add_argument("--timeout", type=int, default=240)
    parser.add_argument("--run-label", default="device")
    parser.add_argument("--prepare-junit", action="store_true")
    parser.add_argument("--device-results-root")
    args = parser.parse_args()
    if args.selftest:
        selftest()
    elif args.prepare_junit:
        prepare_junit()
    elif args.device:
        run_device(args.device, args.classes_file, args.timeout, args.run_label)
    else:
        result = summarize_device_folder(args.device_results_root) if args.device_results_root else summarize_xml(args.xml) if args.xml else inventory()
        rendered = json.dumps(result, ensure_ascii=False, indent=2) + "\n"
        if args.out:
            Path(args.out).write_text(rendered, encoding="utf-8")
            print(json.dumps({"output": args.out, "assets": {k: {"groupsRead": v["groupsRead"], "questionsRead": v["questionsRead"], "issues": len(v["issues"])} for k, v in result.get("assets", {}).items()}, "totals": result.get("totals"), "manifestIssues": result.get("manifestIssues")}, ensure_ascii=False))
        else:
            print(rendered)
