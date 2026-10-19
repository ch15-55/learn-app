"""Create a small shareable record; keep raw app files and APKs outside Git."""
from pathlib import Path
import hashlib
import json
import re
import shutil
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[2]
WORK = Path("F:/yanxu-acceptance-202-20261019")
OUT = ROOT / "requirements/evidence/acceptance-2.0.2"
OUT.mkdir(parents=True, exist_ok=True)
classes = ["Acceptance202DeviceTest", "Acceptance202CoreTest", "Acceptance1717ContractTest", "RepositoryIntegrationTest",
           "PrintPdfDeviceTest", "PaperExamDeviceTest", "BookEntryDeviceTest", "RecoveryDeviceTest", "TaskQuizDeviceTest",
           "NavigationTest", "PhoneGuardDeviceTest"]
device = []
for name in classes + ["Acceptance1717UiTest", "reboot-seed", "reboot-verify"]:
    path = WORK / ("device-" + name + ".txt")
    text = path.read_text(encoding="utf-8")
    failed = re.search(r"Tests run: (\d+),\s*Failures: (\d+)", text)
    passed = re.search(r"OK \((\d+) tests?\)", text)
    assert failed or passed, "No completed result: " + name
    device.append({"suite": name, "tests": int((failed or passed)[1]), "failures": int(failed[2]) if failed else 0,
                   "failedMethods": re.findall(r"^\d+\) ([^\n]+)", text, re.MULTILINE)})
    shutil.copy2(path, OUT / path.name)
unit = {"tests": 0, "failures": 0, "errors": 0, "skipped": 0, "classes": 0, "failedMethods": []}
for path in (WORK / "source/app/build/test-results/testDebugUnitTest").glob("TEST-*.xml"):
    result = ET.parse(path).getroot()
    unit["classes"] += 1
    for key in ("tests", "failures", "errors", "skipped"):
        unit[key] += int(result.get(key, "0"))
    for case in result.findall("testcase"):
        for failure in case.findall("failure") + case.findall("error"):
            unit["failedMethods"].append({"class": case.get("classname"), "method": case.get("name"), "message": failure.get("message")})
    if "Acceptance202" in path.name:
        shutil.copy2(path, OUT / path.name)
files = ["audit202-repeat-ocr.png", "audit202-repeat-ocr.txt", "audit202-reopen-pdf.png", "audit202-reopen-pdf.txt",
         "accept1717-ui-share-after-click.png", "accept1717-ui-share-after-click.txt", "accept1717-ui-large-font-card.png",
         "accept1717-ui-large-font-card.txt", "accept1717-cache-cleanup.json", "accept1717-fault-report.json",
         "accept1717-shelf-self-report.json", "accept1717-quick-window-end.json"]
for name in files:
    path = WORK / "device-files" / name
    assert path.is_file(), path
    shutil.copy2(path, OUT / name)
installed = json.loads((WORK / "installed-verification.json").read_text(encoding="utf-8"))
summary = {"target": "2.0.2 / code45", "releaseSourceCommit": "a1ed56bb4be5014847dfe4ad0144efd68a7e0853",
           "frozenAuditCommit": "9af5922", "installed": installed, "unit": unit, "deviceSuites": device,
           "deviceTotal": sum(x["tests"] for x in device), "deviceFailures": sum(x["failures"] for x in device),
           "confirmedDefectGroups": 21, "unattributedHistoricalDeviceFailures": 9,
           "paidAiCalls": 0, "productionSourceModified": False, "appVersionModified": False}
(OUT / "summary.json").write_text(json.dumps(summary, ensure_ascii=False, indent=2), encoding="utf-8")
for name in ("gradle-audit.log", "gradle-device-build.log", "gradle-core-build.log", "gradle-jvm-final.log", "core-and-reboot.log", "core-final.log", "installed-verification.json"):
    shutil.copy2(WORK / name, OUT / name)
for path in OUT.iterdir():
    if path.is_file() and path.suffix != ".png":
        normalized = "\n".join(line.rstrip() for line in path.read_text(encoding="utf-8-sig").splitlines()).strip("\n") + "\n"
        path.write_text(normalized, encoding="utf-8", newline="\n")
(OUT / "SHA256SUMS.txt").write_text("\n".join(hashlib.sha256(p.read_bytes()).hexdigest() + "  " + p.name for p in sorted(OUT.iterdir()) if p.is_file() and p.name != "SHA256SUMS.txt") + "\n", encoding="utf-8", newline="\n")
print(json.dumps({"unit": {k:v for k,v in unit.items() if k != "failedMethods"}, "deviceTotal":summary["deviceTotal"],
                  "deviceFailures":summary["deviceFailures"], "evidenceFiles":len(list(OUT.iterdir()))}, indent=2))
