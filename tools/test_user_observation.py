"""Synthetic fixtures verify the gate, never count as real student observations."""
from datetime import date, datetime, timedelta, timezone
import hashlib
import json
import tempfile
import unittest
from pathlib import Path
import zipfile

from check_user_observation import ROOT, review


class ObservationTest(unittest.TestCase):
    def setUp(self):
        (ROOT / "build").mkdir(exist_ok=True)
        tmp = tempfile.TemporaryDirectory(prefix="observation-test-", dir=ROOT / "build")
        self.addCleanup(tmp.cleanup)
        self.path = Path(tmp.name) / "fixture.zip"
        self.start = date(2026, 10, 1)
        self.today = date(2026, 10, 8)
        timestamp = int(datetime(2026, 10, 8, tzinfo=timezone(timedelta(hours=8))).timestamp()*1000)
        self.bundle = {"format": "yanxu-backup", "version": 1, "exportedAt": timestamp,
                       "data": {"tasks": [], "sessions": [], "reflections": []}}
        for offset in range(7):
            ds = (self.start + timedelta(days=offset)).isoformat()
            self.bundle["data"]["tasks"].append({"id": str(offset), "date": ds, "minutes": 30, "status": "已完成"})
            self.bundle["data"]["sessions"].append({"id": str(offset), "taskId": str(offset), "date": ds,
                                                     "seconds": 2400, "recordedAt": timestamp-1})
            self.bundle["data"]["reflections"].append({"date": ds, "understanding": "fixture", "difficulty": "fixture", "adjustment": "fixture"})

    def run_review(self, bad_hash=False):
        raw = json.dumps(self.bundle, ensure_ascii=False).encode()
        with zipfile.ZipFile(self.path, "w") as archive:
            archive.writestr("data.json", raw)
            archive.writestr("checksums.json", json.dumps({"data.json": "bad" if bad_hash else hashlib.sha256(raw).hexdigest()}))
        return review(self.path, self.start, self.today)

    def test_positive(self):
        result = self.run_review()
        self.assertEqual(7, result["observedDays"])
        self.assertEqual(40, result["rows"][0]["actualMinutes"])
        self.assertEqual(30, result["rows"][0]["plannedMinutes"])

    def test_missing_day(self):
        self.bundle["data"]["sessions"].pop()
        self.assertEqual(1, self.run_review()["missingDays"])

    def test_labels_without_sessions_are_not_evidence(self):
        self.bundle["data"]["sessions"] = []
        self.assertEqual(0, self.run_review()["observedDays"])

    def test_missing_reflection(self):
        self.bundle["data"]["reflections"].clear()
        self.assertFalse(self.run_review()["loggedCoverageComplete"])

    def test_today_does_not_count_as_full_day(self):
        self.today = date(2026, 10, 7)
        self.bundle["exportedAt"] -= 86400000
        for session in self.bundle["data"]["sessions"]:
            session["recordedAt"] -= 86400000
        self.assertEqual(6, self.run_review()["observedDays"])

    def test_future_data(self):
        self.bundle["data"]["sessions"][0]["date"] = "2099-01-01"
        with self.assertRaises(ValueError):
            self.run_review()

    def test_hash_corruption(self):
        with self.assertRaises(ValueError):
            self.run_review(True)

    def test_duplicate_sessions(self):
        self.bundle["data"]["sessions"].append(self.bundle["data"]["sessions"][0])
        with self.assertRaises(ValueError):
            self.run_review()


if __name__ == "__main__":
    suite = unittest.defaultTestLoader.loadTestsFromTestCase(ObservationTest)
    expected = suite.countTestCases()
    result = unittest.TextTestRunner(verbosity=1).run(suite)
    print(f"OBSERVATION_SELFTEST read={result.testsRun} expected={expected} missing={expected-result.testsRun}")
    raise SystemExit(not result.wasSuccessful())
