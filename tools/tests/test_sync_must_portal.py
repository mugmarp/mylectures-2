#!/usr/bin/env python3
from __future__ import annotations

import json
import sys
import tempfile
import unittest
from pathlib import Path

TOOLS_DIR = Path(__file__).resolve().parent.parent
if str(TOOLS_DIR) not in sys.path:
    sys.path.insert(0, str(TOOLS_DIR))

import sync_must_portal as sync  # noqa: E402


def sample_calendar() -> dict:
    return {
        "schema_version": 1,
        "academic_year": "2026/2027",
        "memo_ref": "MUST 5/13",
        "source": "MUST Academic Registrar",
        "last_updated": 1796947200000,
        "semesters": [
            {
                "number": 1,
                "label": "Semester 1",
                "start_date": "2026-08-24",
                "teaching_start_date": "2026-08-31",
                "end_date": "2026-12-12",
                "exam_start_date": "2026-11-27",
                "exam_end_date": "2026-12-12",
                "exam_status": "FINAL",
                "exam_version_label": "2026/2027 End of Semester I Final Examinations Timetable",
            },
            {
                "number": 2,
                "label": "Semester 2",
                "start_date": "2027-01-23",
                "teaching_start_date": "2027-01-25",
                "end_date": "2027-05-28",
                "exam_start_date": "2027-05-17",
                "exam_end_date": "2027-05-28",
                "exam_status": "NOT_PUBLISHED",
                "exam_version_label": "Semester 2 Examinations (Pending)",
            },
        ],
        "milestones": [
            {
                "id": "sem1_exams",
                "title": "Semester 1 Final Examinations",
                "description": "End of Semester 1 university examinations period.",
                "date_display": "Nov 27 – Dec 12, 2026",
                "start_date": "2026-11-27",
                "end_date": "2026-12-12",
                "phase": "EXAMINATIONS",
                "is_holiday": False,
            },
            {
                "id": "sem2_exams",
                "title": "Semester 2 Final Examinations",
                "description": "End of academic year examinations.",
                "date_display": "May 17 – May 28, 2027",
                "start_date": "2027-05-17",
                "end_date": "2027-05-28",
                "phase": "EXAMINATIONS",
                "is_holiday": False,
            },
        ],
    }


def make_exam_html(heading: str, date_headers: list[str], uneven_body: bool = False) -> str:
    th_cells = "".join(f"<th>{h}</th>" for h in date_headers)
    extra_td = "<td>Extra</td>" if uneven_body else ""
    body_cells = "<td>08:00-11:00</td>" + "".join("<td>CVE1101</td>" for _ in date_headers) + extra_td
    return f"""
    <html><head><title>{heading}</title></head>
    <body>
      <!-- <a href="old_exams.html">Old Exams</a> -->
      <h2><strong>{heading}</h2>
    <body>
      <table>
        <caption>CVE I</caption>
        <tr><th>Time</th>{th_cells}</tr>
        <tr>{body_cells}</tr>
      </table>
    </body></html>
    """


def make_teaching_html(heading: str, cohorts: list[str], sessions_per_cohort: int = 2) -> str:
    days = ["Monday", "Tuesday", "Wednesday", "Thursday", "Friday"]
    tables = []
    for c_idx, cohort in enumerate(cohorts):
        rows = [
            f"<tr><th>Time</th>{''.join(f'<th>{d}</th>' for d in days)}</tr>"
        ]
        for s_idx in range(sessions_per_cohort):
            start_h = 8 + s_idx * 2
            slot = f"{start_h:02d}:00-{start_h + 2:02d}:00"
            code = f"CVE{1100 + c_idx * 10 + s_idx}"
            cell = f"{code}<br>Structural Analysis<br>THEORY<br>Dr. Okello<br>LT1"
            rows.append(
                f"<tr><td>{slot}</td><td>{cell}</td><td></td><td></td><td></td><td></td></tr>"
            )
        tables.append(f"<table><caption>{cohort}</caption>{''.join(rows)}</table>")
    return f"<html><head><title>{heading}</title></head><body><h1>{heading}</h1>{''.join(tables)}</body></html>"


class SyncMustPortalTests(unittest.TestCase):
    def test_discover_portal_links_strips_comments_and_ignores_hashes(self) -> None:
        root_html = """
        <html><body>
          <!-- <a href="index_end_of_semseter.html">Commented Out Exams</a> -->
          <!-- <a href="index_mba_teaching_timetable.html">Old Teaching</a> -->
          <a href="#"><strong>End of Semester Exams</strong>
          <a href="javascript:void(0)">Monitoring Team</a>
          <a href="https://evil.example.com/index_end_of_semseter.html">Fake Exams</a>
          <a href="index_teaching.html">Teaching Timetable</a>
        </body></html>
        """
        discovered = sync.discover_portal_links(root_html)
        self.assertEqual(discovered.teaching_url, "https://timetable.must.ac.ug/index_teaching.html")
        self.assertTrue(discovered.teaching_explicit)
        self.assertIsNone(discovered.exam_url)
        self.assertIsNone(discovered.monitoring_url)
        self.assertTrue(any("No active exam timetable link" in w for w in discovered.warnings))

    def test_discover_portal_links_accepts_live_semseter_spelling_and_monitoring(self) -> None:
        root_html = """
        <html><body>
          <a href="index_teaching.html">Final Teaching Timetable</a>
          <a href="index_end_of_semseter.html">End of Semester Final Examinations</a>
          <a href="index_examination_monitoring_team.html">Examination Monitoring Team</a>
          <a href="index_rooms_end_of_semseter.html">Exam Rooms</a>
        </body></html>
        """
        discovered = sync.discover_portal_links(root_html)
        self.assertEqual(discovered.exam_url, "https://timetable.must.ac.ug/index_end_of_semseter.html")
        self.assertEqual(
            discovered.monitoring_url,
            "https://timetable.must.ac.ug/index_examination_monitoring_team.html",
        )

    def test_outlier_year_repair_fixes_live_2023_typo_and_uneven_rows(self) -> None:
        headers = [
            "Friday,27 November 2026",
            "Monday,30th November 2026",
            "Wednesday,9th December 2026",
            "Thursday ,10th December 2023",
            "Friday,11th December 2026",
            "Saturday,12th December 2026 (Closing of SemesterI)",
        ]
        raw_html = make_exam_html(
            "2026/2027 END OF SEMESTER I FINAL EXAMINATIONS TIMETABLE",
            headers,
            uneven_body=True,
        )
        parsed = sync.parse_exam_html(raw_html)
        self.assertEqual(parsed.status, "FINAL")
        self.assertEqual(parsed.academic_year, "2026/2027")
        self.assertEqual(parsed.semester_number, 1)
        self.assertEqual(parsed.exam_start, "2026-11-27")
        self.assertEqual(parsed.exam_end, "2026-12-12")
        self.assertEqual(parsed.date_count, 6)
        self.assertEqual(len(parsed.repairs), 1)
        self.assertIn("2023-12-10 -> 2026-12-10", parsed.repairs[0])

    def test_final_exam_cannot_be_downgraded_by_draft_or_empty(self) -> None:
        cal = sample_calendar()
        draft = sync.ExamParseResult(
            status="DRAFT",
            academic_year="2026/2027",
            semester_number=1,
            exam_start="2026-12-01",
            exam_end="2026-12-15",
            version_label="2026/2027 Semester I Draft 2 Examinations",
        )
        merged, changed, notes = sync.merge_exam_into_calendar(cal, draft, now_ms=9999999999999)
        self.assertFalse(changed)
        self.assertEqual(merged["semesters"][0]["exam_status"], "FINAL")
        self.assertEqual(merged["semesters"][0]["exam_start_date"], "2026-11-27")
        self.assertEqual(merged["last_updated"], cal["last_updated"])
        self.assertTrue(any("blocked incoming DRAFT" in n for n in notes))

        empty = sync.parse_exam_html("<html><body></body></html>")
        merged2, changed2, _ = sync.merge_exam_into_calendar(cal, empty, now_ms=9999999999999)
        self.assertFalse(changed2)
        self.assertEqual(merged2["semesters"][0]["exam_status"], "FINAL")

    def test_draft_on_unpublished_semester_records_draft_without_moving_milestone(self) -> None:
        cal = sample_calendar()
        draft = sync.ExamParseResult(
            status="DRAFT",
            academic_year="2026/2027",
            semester_number=2,
            exam_start="2027-05-10",
            exam_end="2027-05-25",
            version_label="2026/2027 Semester II Draft 1 Examinations",
        )
        merged, changed, _ = sync.merge_exam_into_calendar(cal, draft, now_ms=1800000000000)
        self.assertTrue(changed)
        self.assertEqual(merged["semesters"][1]["exam_status"], "DRAFT")
        # Milestone stays untouched until FINAL is published
        self.assertEqual(merged["milestones"][1]["start_date"], "2027-05-17")
        self.assertEqual(merged["last_updated"], 1800000000000)

    def test_final_promotion_updates_semester_milestone_and_is_idempotent(self) -> None:
        cal = sample_calendar()
        final_sem2 = sync.ExamParseResult(
            status="FINAL",
            academic_year="2026/2027",
            semester_number=2,
            exam_start="2027-05-12",
            exam_end="2027-05-26",
            version_label="2026/2027 End of Semester II Final Examinations Timetable",
        )
        monitoring_mismatch = sync.ExamParseResult(
            status="FINAL",
            academic_year="2026/2027",
            semester_number=2,
            exam_start="2027-05-13",
            exam_end="2027-05-26",
        )
        merged, changed, notes = sync.merge_exam_into_calendar(
            cal, final_sem2, monitoring_result=monitoring_mismatch, now_ms=1805000000000
        )
        self.assertTrue(changed)
        self.assertEqual(merged["semesters"][1]["exam_status"], "FINAL")
        self.assertEqual(merged["semesters"][1]["exam_start_date"], "2027-05-12")
        self.assertEqual(merged["semesters"][1]["exam_end_date"], "2027-05-26")
        self.assertEqual(merged["milestones"][1]["start_date"], "2027-05-12")
        self.assertEqual(merged["milestones"][1]["date_display"], "May 12 – May 26, 2027")
        self.assertEqual(sync.validate_calendar_schema(merged), [])
        self.assertTrue(any("Cross-check warning" in n for n in notes))

        # Re-running with identical data must be a no-op (no timestamp bump)
        merged_again, changed_again, _ = sync.merge_exam_into_calendar(
            merged, final_sem2, now_ms=1809000000000
        )
        self.assertFalse(changed_again)
        self.assertEqual(merged_again["last_updated"], 1805000000000)

    def test_teaching_parser_and_shrink_and_downgrade_guards(self) -> None:
        html_doc = make_teaching_html(
            "2026/2027 SEMESTER II FINAL TEACHING TIMETABLE",
            cohorts=["CVE I", "BCS II"],
            sessions_per_cohort=2,
        )
        parsed = sync.parse_teaching_html(html_doc)
        self.assertEqual(parsed.status, "FINAL")
        self.assertEqual(parsed.academic_year, "2026/2027")
        self.assertEqual(parsed.semester_number, 2)
        self.assertEqual(len(parsed.entries), 4)
        self.assertEqual(parsed.entries[0]["course_code"], "CVE1110")
        self.assertEqual(parsed.entries[0]["session_type"], "THEORY")

        # Existing FINAL Semester 1 with 100 entries rejects collapsed scrape (4 < 100)
        existing_meta = {
            "version_label": "Final Timetable",
            "status": "Official Final",
            "is_final": True,
            "draft_number": None,
            "academic_year": "2026/2027",
            "semester": "Semester 1",
            "total_sessions": 100,
            "last_updated": 1728518400000,
        }
        existing_entries = [{"natural_key": f"k{i}"} for i in range(100)]
        _, _, changed_shrink, notes_shrink = sync.evaluate_teaching_update(
            existing_meta, existing_entries, parsed, allow_shrink=False, now_ms=1800000000000
        )
        self.assertFalse(changed_shrink)
        self.assertTrue(any("collapsed teaching scrape" in n for n in notes_shrink))

        # With allow_shrink=True, promotion succeeds and writes real epoch millis
        new_meta, new_entries, changed_ok, _ = sync.evaluate_teaching_update(
            existing_meta, existing_entries, parsed, allow_shrink=True, now_ms=1800000000000
        )
        self.assertTrue(changed_ok)
        self.assertEqual(len(new_entries), 4)
        self.assertEqual(new_meta["semester"], "Semester 2")
        self.assertEqual(new_meta["last_updated"], 1800000000000)

        # Same-term DRAFT cannot downgrade FINAL
        draft_parsed = sync.TeachingParseResult(
            status="DRAFT",
            draft_number=2,
            academic_year="2026/2027",
            semester_number=2,
            version_label="2026/2027 Semester II Draft 2",
            entries=parsed.entries,
        )
        _, _, changed_draft, notes_draft = sync.evaluate_teaching_update(
            new_meta, new_entries, draft_parsed, allow_shrink=True, now_ms=1801000000000
        )
        self.assertFalse(changed_draft)
        self.assertTrue(any("blocked incoming DRAFT" in n for n in notes_draft))

    def test_cli_dry_run_and_write_modes_with_local_fixtures(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            tmp_path = Path(tmp)
            assets = tmp_path / "assets"
            assets.mkdir()
            cal_file = assets / "academic_calendar.json"
            cal_file.write_text(json.dumps(sample_calendar(), indent=2), encoding="utf-8")

            root_fixture = tmp_path / "root.html"
            root_fixture.write_text(
                '<a href="index_end_of_semseter.html">Exams</a>', encoding="utf-8"
            )
            exam_fixture = tmp_path / "exam.html"
            exam_fixture.write_text(
                make_exam_html(
                    "2026/2027 END OF SEMESTER II FINAL EXAMINATIONS TIMETABLE",
                    ["Wednesday,12 May 2027", "Wednesday,26 May 2027"],
                ),
                encoding="utf-8",
            )
            summary_file = tmp_path / "summary.md"

            # Dry run leaves file untouched
            original_text = cal_file.read_text(encoding="utf-8")
            rc = sync.main([
                "--assets-dir", str(assets),
                "--root-file", str(root_fixture),
                "--exam-file", str(exam_fixture),
                "--skip-teaching-export",
                "--dry-run",
                "--summary-file", str(summary_file),
            ])
            self.assertEqual(rc, 0)
            self.assertEqual(cal_file.read_text(encoding="utf-8"), original_text)
            self.assertIn("Calendar asset changed", summary_file.read_text(encoding="utf-8"))

            # Real run writes validated update
            rc2 = sync.main([
                "--assets-dir", str(assets),
                "--root-file", str(root_fixture),
                "--exam-file", str(exam_fixture),
                "--skip-teaching-export",
            ])
            self.assertEqual(rc2, 0)
            updated = json.loads(cal_file.read_text(encoding="utf-8"))
            self.assertEqual(updated["semesters"][1]["exam_status"], "FINAL")
            self.assertEqual(updated["semesters"][1]["exam_start_date"], "2027-05-12")
            self.assertEqual(sync.validate_calendar_schema(updated), [])


if __name__ == "__main__":
    unittest.main()
