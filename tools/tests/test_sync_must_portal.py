#!/usr/bin/env python3
from __future__ import annotations

import gzip
import json
import sys
import tempfile
import unittest
import urllib.error
import urllib.request
from pathlib import Path
from unittest import mock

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
        self.assertEqual(parsed.entries[0]["course_title"], "Structural Analysis")
        self.assertEqual(parsed.entries[0]["session_type"], "THEORY")
        self.assertEqual(parsed.entries[0]["lecturer"], "Dr. Okello")
        self.assertEqual(parsed.entries[0]["room"], "LT1")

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

    def test_rowspan_merges_multi_hour_block_and_sanitizes_slash_keys(self) -> None:
        html_doc = """
        <html><head><title>2026/2027 SEMESTER I FINAL TEACHING TIMETABLE</title></head>
        <body><h1>2026/2027 SEMESTER I FINAL TEACHING TIMETABLE</h1>
        <table><caption>AB- MED/PCH</caption>
          <tr><th>Time</th><th>Monday</th><th>Tuesday</th></tr>
          <tr><td>08:00-09:00</td><td rowspan="2">OBG3122/SUG3122<br>Clinical Rotation<br>CLINICAL<br>Dr. Kato<br>Ward 4</td><td></td></tr>
          <tr><td>09:00-10:00</td><td></td></tr>
        </table></body></html>
        """
        parsed = sync.parse_teaching_html(html_doc)
        self.assertEqual(len(parsed.entries), 1)
        entry = parsed.entries[0]
        self.assertEqual(entry["natural_key"], "AB- MED_PCH|OBG3122_SUG3122|Monday|08:00")
        self.assertEqual(entry["program_group"], "AB- MED/PCH")
        self.assertEqual(entry["course_code"], "OBG3122/SUG3122")
        self.assertEqual(entry["time_slot"], "08:00-09:00")
        self.assertEqual(entry["start_time"], "08:00")
        self.assertEqual(entry["end_time"], "10:00")
        self.assertEqual(entry["lecturer"], "Dr. Kato")
        self.assertEqual(entry["room"], "Ward 4")

    def test_metadata_priority_final_draft_and_table_only_page(self) -> None:
        # Lower heading mentioning provisional notice must not downgrade FINAL title
        m_final = sync.parse_page_metadata(
            title="2026/2027 Semester II FINAL Examination Timetable",
            headings=["2026/2027 Semester II FINAL Examination Timetable", "Provisional room notice below"],
            tables=[sync.HtmlTable()],
            primary_headings=["2026/2027 Semester II FINAL Examination Timetable"],
        )
        self.assertEqual(m_final.version_status, "FINAL")

        # FINAL DRAFT must be treated as DRAFT, never FINAL
        m_final_draft = sync.parse_page_metadata(
            title="2026/2027 Semester II FINAL DRAFT Examinations",
            headings=[],
            tables=[sync.HtmlTable()],
            primary_headings=[],
        )
        self.assertEqual(m_final_draft.version_status, "DRAFT")

        # Generic table page without timetable keyword stays NOT_PUBLISHED
        m_notice = sync.parse_page_metadata(
            title="Maintenance Notice",
            headings=[],
            tables=[sync.HtmlTable()],
            primary_headings=[],
        )
        self.assertEqual(m_notice.version_status, "NOT_PUBLISHED")

    def test_outlier_year_tie_and_smart_title_case(self) -> None:
        dates, repairs = sync.parse_header_dates_with_outlier_repair(
            ["Monday 1 Dec 2023", "Tuesday 2 Dec 2026"]
        )
        self.assertEqual(repairs, [])
        self.assertEqual([d.year for d in dates], [2023, 2026])

        self.assertEqual(
            sync.smart_title_case("2026/2027 END OF SEMESTER II FINAL EXAMINATIONS TIMETABLE (CVE/MBA)"),
            "2026/2027 End of Semester II Final Examinations Timetable (CVE/MBA)",
        )

    def test_redirect_handler_pins_origin_and_gzip_decompress_is_bounded(self) -> None:
        handler = sync._PortalRedirectHandler()
        req = urllib.request.Request("https://timetable.must.ac.ug/index_teaching.html")
        with self.assertRaises(urllib.error.HTTPError):
            handler.redirect_request(req, None, 302, "Found", {}, "https://evil.example.com/p.html")
        with self.assertRaises(urllib.error.HTTPError):
            handler.redirect_request(req, None, 302, "Found", {}, "http://timetable.must.ac.ug/index_teaching.html")

        compressed = gzip.compress(b"<html><body>ok</body></html>")
        self.assertEqual(sync._decompress_gzip_bounded(compressed, 1024), b"<html><body>ok</body></html>")
        huge = gzip.compress(b"A" * 2048)
        with self.assertRaises(ValueError):
            sync._decompress_gzip_bounded(huge, 1024)

    def test_order_independent_diff_duplicate_rejection_and_pair_rollback(self) -> None:
        e1 = {"natural_key": "A|C1|Monday|08:00", "course_code": "C1"}
        e2 = {"natural_key": "A|C2|Monday|10:00", "course_code": "C2"}
        existing_meta = {
            "version_label": "Final Timetable",
            "status": "Official Final",
            "is_final": True,
            "draft_number": None,
            "academic_year": "2026/2027",
            "semester": "Semester 1",
            "total_sessions": 2,
            "last_updated": 1700000000000,
        }
        reordered = sync.TeachingParseResult(
            status="FINAL",
            academic_year="2026/2027",
            semester_number=1,
            entries=[e2, e1],
        )
        _, _, changed, _ = sync.evaluate_teaching_update(
            existing_meta, [e1, e2], reordered, allow_shrink=True
        )
        self.assertFalse(changed)

        duped = sync.TeachingParseResult(
            status="FINAL",
            academic_year="2026/2027",
            semester_number=1,
            entries=[e1, dict(e1)],
        )
        _, _, changed_dup, notes_dup = sync.evaluate_teaching_update(
            existing_meta, [e1, e2], duped, allow_shrink=True
        )
        self.assertFalse(changed_dup)
        self.assertTrue(any("duplicate natural_key" in n for n in notes_dup))

        with tempfile.TemporaryDirectory() as tmp:
            p1 = Path(tmp) / "export.json"
            p2 = Path(tmp) / "meta.json"
            p1.write_text('["original"]\n', encoding="utf-8")
            p2.write_text('{"v": 1}\n', encoding="utf-8")
            orig_write = sync.atomic_write_json

            def fail_second(path: Path, data: object) -> None:
                if path == p2:
                    raise OSError("simulated disk full")
                orig_write(path, data)

            with mock.patch.object(sync, "atomic_write_json", side_effect=fail_second):
                with self.assertRaises(OSError):
                    sync.write_json_pair_atomic(p1, ["new"], p2, {"v": 2})

            self.assertEqual(p1.read_text(encoding="utf-8"), '["original"]\n')
            self.assertEqual(p2.read_text(encoding="utf-8"), '{"v": 1}\n')

    def test_multi_entry_cell_splitting_hr_and_stacked_codes_with_rowspan(self) -> None:
        html_doc = """
        <html><head><title>2026/2027 SEMESTER I FINAL TEACHING TIMETABLE</title></head>
        <body><h1>2026/2027 SEMESTER I FINAL TEACHING TIMETABLE</h1>
        <table><caption>BIT I</caption>
          <tr><th>Time</th><th>Monday</th><th>Tuesday</th></tr>
          <tr>
            <td>08:00-09:00</td>
            <td rowspan="2">CSC1101<br>Intro to Computing<br>Dr. A<br>LT1<hr>MTH1102<br>Calculus I<br>Dr. B<br>LT2</td>
            <td>OBG3122/SUG3122<br>Combined Rotation<br>CLINICAL<br>Dr. C<br>Ward 4<br>PHY1103<br>Applied Physics<br>Dr. D<br>S101</td>
          </tr>
          <tr><td>09:00-10:00</td><td></td></tr>
        </table></body></html>
        """
        parsed = sync.parse_teaching_html(html_doc)
        self.assertEqual(len(parsed.entries), 4)
        by_code = {e["course_code"]: e for e in parsed.entries}

        self.assertEqual(by_code["CSC1101"]["end_time"], "10:00")
        self.assertEqual(by_code["CSC1101"]["room"], "LT1")
        self.assertEqual(by_code["MTH1102"]["end_time"], "10:00")
        self.assertEqual(by_code["MTH1102"]["room"], "LT2")

        # Slash-combined single code stays intact while stacked next course code splits cleanly
        self.assertIn("OBG3122/SUG3122", by_code)
        self.assertEqual(by_code["OBG3122/SUG3122"]["natural_key"], "BIT I|OBG3122_SUG3122|Tuesday|08:00")
        self.assertEqual(by_code["OBG3122/SUG3122"]["end_time"], "09:00")
        self.assertEqual(by_code["PHY1103"]["room"], "S101")
        self.assertEqual(by_code["PHY1103"]["lecturer"], "Dr. D")

    def test_inline_cohorts_and_shared_with_aggregation(self) -> None:
        html_doc = """
        <html><head><title>2026/2027 SEMESTER I FINAL TEACHING TIMETABLE</title></head>
        <body><h1>2026/2027 SEMESTER I FINAL TEACHING TIMETABLE</h1>
        <table><caption>BCS I</caption>
          <tr><th>Time</th><th>Monday</th><th>Tuesday</th></tr>
          <tr>
            <td>08:00-09:00</td>
            <td rowspan="2">CSC1101<br>Programming<br>LECTURE<br>Dr. Kato<br>LT1<br>With: BNS III, MBR III &amp; BCS I</td>
            <td>MED2100<br>Grand Round</td>
          </tr>
          <tr><td>09:00-10:00</td><td></td></tr>
        </table>
        <table><caption>BIT I</caption>
          <tr><th>Time</th><th>Monday</th><th>Tuesday</th></tr>
          <tr>
            <td>08:00-09:00</td>
            <td rowspan="2">CSC1101<br>Programming<br>LECTURE<br>Dr. Kato<br>lt1</td>
            <td>MED2100<br>Grand Round</td>
          </tr>
          <tr><td>09:00-10:00</td><td></td></tr>
        </table>
        <table><caption>BSE I</caption>
          <tr><th>Time</th><th>Monday</th><th>Tuesday</th></tr>
          <tr>
            <td>08:00-09:00</td>
            <td>CSC1101<br>Programming<br>LECTURE<br>Dr. Kato<br>LT1</td>
            <td>MED2100<br>Grand Round</td>
          </tr>
        </table></body></html>
        """
        parsed = sync.parse_teaching_html(html_doc)
        self.assertEqual(len(parsed.entries), 6)

        for entry in parsed.entries:
            self.assertNotIn("_inline_cohorts", entry)
            self.assertNotIn(entry["program_group"], entry["shared_with"])
            self.assertEqual(entry["shared_with"], sorted(set(entry["shared_with"])))

        by_key = {(e["program_group"], e["course_code"]): e for e in parsed.entries}

        # BCS I and BIT I share the 08:00-10:00 rowspan block; BSE I only spans 08:00-09:00
        bcs_csc = by_key[("BCS I", "CSC1101")]
        self.assertEqual(bcs_csc["lecturer"], "Dr. Kato")
        self.assertEqual(bcs_csc["room"], "LT1")
        self.assertEqual(bcs_csc["shared_with"], ["BIT I", "BNS III", "MBR III"])

        bit_csc = by_key[("BIT I", "CSC1101")]
        self.assertEqual(bit_csc["shared_with"], ["BCS I"])

        bse_csc = by_key[("BSE I", "CSC1101")]
        self.assertEqual(bse_csc["shared_with"], [])

        # room=None sessions sharing the exact slot still aggregate across cohorts
        self.assertEqual(by_key[("BCS I", "MED2100")]["shared_with"], ["BIT I", "BSE I"])
        self.assertEqual(by_key[("BIT I", "MED2100")]["shared_with"], ["BCS I", "BSE I"])
        self.assertEqual(by_key[("BSE I", "MED2100")]["shared_with"], ["BCS I", "BIT I"])

        # Unique natural keys across all cohort entries
        keys = [e["natural_key"] for e in parsed.entries]
        self.assertEqual(len(keys), len(set(keys)))

        # Aggregation is idempotent
        self.assertEqual(sync.aggregate_shared_cohorts(parsed.entries), parsed.entries)

    def test_inline_shared_line_does_not_become_title_or_lecturer(self) -> None:
        parsed = sync._parse_teaching_cell("CSC1101\n(Shared with: BIT I, BSE I)")
        self.assertIsNotNone(parsed)
        assert parsed is not None
        self.assertEqual(parsed["course_title"], "CSC1101")
        self.assertIsNone(parsed["lecturer"])
        self.assertIsNone(parsed["room"])
        self.assertNotIn("_inline_cohorts", parsed)

    def test_five_digit_codes_special_blocks_and_must_rooms(self) -> None:
        html_doc = """
        <html><head><title>2026/2027 SEMESTER I FINAL TEACHING TIMETABLE</title></head>
        <body><h1>2026/2027 SEMESTER I FINAL TEACHING TIMETABLE</h1>
        <table><caption>Chemistry- Maths</caption>
          <tr><th>Time</th><th>Monday</th><th>Tuesday</th><th>Wednesday</th></tr>
          <tr>
            <td>08:00-10:00</td>
            <td>MTH41101<br>Calculus<br>MCH 1<br>Nabakoza Peace</td>
            <td>GRAND ROUND<br>PLT</td>
            <td>BM-REP<br>BME Research<br>William Wasswa<br>IMSG02</td>
          </tr>
          <tr>
            <td>10:00-12:00</td>
            <td>GEN41102<br>Ecology<br>Pharmacy L1</td>
            <td>CLINICAL / WARD TIME<br>Wards</td>
            <td>MLS LAB Placement<br>Resource Center</td>
          </tr>
        </table></body></html>
        """
        parsed = sync.parse_teaching_html(html_doc)
        by_code = {e["course_code"]: e for e in parsed.entries}
        self.assertEqual(len(by_code), 6)
        self.assertEqual(by_code["MTH41101"]["room"], "MCH 1")
        self.assertEqual(by_code["MTH41101"]["lecturer"], "Nabakoza Peace")
        self.assertEqual(by_code["GRAND"]["room"], "PLT")
        self.assertIsNone(by_code["GRAND"]["lecturer"])
        self.assertEqual(by_code["BM-REP"]["room"], "IMSG02")
        self.assertEqual(by_code["BM-REP"]["lecturer"], "William Wasswa")
        self.assertEqual(by_code["GEN41102"]["room"], "Pharmacy L1")
        self.assertEqual(by_code["CLINICAL"]["room"], "Wards")
        self.assertEqual(by_code["MLS"]["room"], "Resource Center")

    def test_inline_cohort_false_positives_and_balanced_parens(self) -> None:
        self.assertEqual(sync._extract_inline_cohorts("With: BNS III, MBR III"), ["BNS III", "MBR III"])
        self.assertEqual(sync._extract_inline_cohorts("(With: BNS III & MBR III)"), ["BNS III", "MBR III"])
        self.assertEqual(
            sync._extract_inline_cohorts("Shared with: BNS III (Group A)"),
            ["BNS III (Group A)"],
        )
        # Reject prose, person names, missing colon, and unbalanced parens
        self.assertIsNone(sync._extract_inline_cohorts("With Dr. Kato"))
        self.assertIsNone(sync._extract_inline_cohorts("With: Dr. Kato"))
        self.assertIsNone(sync._extract_inline_cohorts("With emphasis on lab safety"))
        self.assertIsNone(sync._extract_inline_cohorts("With: emphasis on lab safety"))
        self.assertIsNone(sync._extract_inline_cohorts("With: BNS III) trailing"))

        # Ensure 'With Dr. Kato' is kept as lecturer, not dropped into shared_with
        parsed = sync._parse_teaching_cell("CSC1101\nAlgorithms\nWith Dr. Kato\nGFL01")
        assert parsed is not None
        self.assertEqual(parsed["lecturer"], "With Dr. Kato")
        self.assertEqual(parsed["room"], "GFL01")

    def test_same_code_split_collision_disambiguation_and_key_sanitization(self) -> None:
        self.assertEqual(sync.sanitize_natural_key_part(r"A/B|C\D"), "A_B_C_D")

        html_doc = """
        <html><head><title>2026/2027 SEMESTER I FINAL TEACHING TIMETABLE</title></head>
        <body><h1>2026/2027 SEMESTER I FINAL TEACHING TIMETABLE</h1>
        <table><caption>BIT I</caption>
          <tr><th>Time</th><th>Monday</th><th>Tuesday</th></tr>
          <tr>
            <td>08:00-09:00</td>
            <td rowspan="2">CSC1101<br>Lecture<br>Dr. A<br>LT1<br>CSC1101<br>Lab<br>Dr. B<br>LT2</td>
            <td>MTH1102<br>Calculus<br>Dr. C<br>TFL02<hr>MTH1102<br>Calculus<br>Dr. C<br>TFL02</td>
          </tr>
          <tr><td>09:00-10:00</td><td></td></tr>
        </table></body></html>
        """
        parsed = sync.parse_teaching_html(html_doc)
        # Distinct rooms for same code are both preserved with unique natural_keys and extended end_time
        mon_entries = [e for e in parsed.entries if e["day"] == "Monday"]
        self.assertEqual(len(mon_entries), 2)
        self.assertEqual({e["room"] for e in mon_entries}, {"LT1", "LT2"})
        self.assertEqual({e["end_time"] for e in mon_entries}, {"10:00"})
        keys = [e["natural_key"] for e in mon_entries]
        self.assertEqual(len(keys), len(set(keys)))
        self.assertIn("BIT I|CSC1101|Monday|08:00", keys)
        self.assertIn("BIT I|CSC1101|Monday|08:00__LT2", keys)

        # Identical duplicate blocks inside one cell collapse cleanly to a single entry
        tue_entries = [e for e in parsed.entries if e["day"] == "Tuesday"]
        self.assertEqual(len(tue_entries), 1)
        self.assertEqual(tue_entries[0]["room"], "TFL02")

    def test_live_portal_unclosed_links_colspan_banner_and_line0_cohorts(self) -> None:
        root_html = """
        <html><body>
          <a href="index_teaching.html">2026/2027 SEMESTER I TEACHING TIMETABLE</a>
          <a href="index_end_of_semseter.html">2026/2027 END OF SEMESTER I EXAMINATIONS TIMETABLE
          === EXAMINATION MONITORING TEAM ===
          <a href="index_examination_monitoring_team.html">MONITORING TEAM<script>var x = 'teaching';</script></a>
        </body></html>
        """
        links = sync.discover_portal_links(root_html)
        self.assertEqual(links.teaching_url, "https://timetable.must.ac.ug/index_teaching.html")
        self.assertEqual(links.exam_url, "https://timetable.must.ac.ug/index_end_of_semseter.html")
        self.assertEqual(
            links.monitoring_url,
            "https://timetable.must.ac.ug/index_examination_monitoring_team.html",
        )

        teach_html = """
        <html><head><title>2026/2027 SEMESTER I FINAL TEACHING TIMETABLE</title></head>
        <body><h1>2026/2027 SEMESTER I FINAL TEACHING TIMETABLE</h1>
        <table><caption>2026/2027 SEMESTER I FINAL TEACHING TIMETABLE</caption>
          <tr><td></td><th colspan="2">MBR I</th></tr>
          <tr><th></th><th>Monday</th><th>Tuesday</th></tr>
          <tr>
            <td>08:00-09:00</td>
            <td rowspan="2">MBR I, PHA I, BSP I<br>PHS1121 Physiology I THEORY<br>Dr. Kato<br>IMS102</td>
            <td>MBR I<br>MTH7102 Model Theory<br>Feresiano Mwesigye<br>S204</td>
          </tr>
          <tr><td>09:00-10:00</td><td></td></tr>
        </table></body></html>
        """
        parsed = sync.parse_teaching_html(teach_html)
        self.assertEqual(len(parsed.entries), 2)
        by_code = {e["course_code"]: e for e in parsed.entries}
        self.assertEqual(by_code["PHS1121"]["program_group"], "MBR I")
        self.assertEqual(by_code["PHS1121"]["course_title"], "Physiology I")
        self.assertEqual(by_code["PHS1121"]["session_type"], "THEORY")
        self.assertEqual(by_code["PHS1121"]["room"], "IMS102")
        self.assertEqual(by_code["PHS1121"]["end_time"], "10:00")
        self.assertEqual(by_code["PHS1121"]["shared_with"], ["BSP I", "PHA I"])
        self.assertEqual(by_code["MTH7102"]["course_title"], "Model Theory")

    def test_slash_joined_clinical_ward_rounds_keep_lecturers_out_of_title(self) -> None:
        teach_html = """
        <html><head><title>2026/2027 SEMESTER I FINAL TEACHING TIMETABLE</title></head>
        <body><h1>2026/2027 SEMESTER I FINAL TEACHING TIMETABLE</h1>
        <table><caption>AB-MED/PCH</caption>
          <tr><th>Time</th><th>Monday</th><th>Tuesday</th><th>Wednesday</th></tr>
          <tr>
            <td>10:00-11:00</td>
            <td rowspan="3">MBR V<br />OBG5112 /SUG5112  /PCH5112 /MED5112<br />Medical Ward<br /></td>
            <td rowspan="3">MBR V<br />OBG5112 /SUG5112  /PCH5112 /MED5112<br />Peter  A. Kalubi, Samuel Jjunju, Musa  Kayondo, Felix Oyania<br />OBG Ward<br /></td>
            <td rowspan="3">MBR III<br />SUG3122  / OBG3122 /PCH3212 /MED3122<br />Samuel Jjunju<br />Wards<br /></td>
          </tr>
          <tr><td>11:00-12:00</td></tr>
          <tr><td>12:00-13:00</td></tr>
        </table></body></html>
        """
        parsed = sync.parse_teaching_html(teach_html)
        by_day = {e["day"]: e for e in parsed.entries}
        self.assertEqual(len(by_day), 3)

        mon = by_day["Monday"]
        self.assertEqual(mon["course_title"], "Clinical Ward Round")
        self.assertIsNone(mon["lecturer"])
        self.assertEqual(mon["room"], "Medical Ward")
        self.assertNotIn("/", mon["natural_key"])

        tue = by_day["Tuesday"]
        self.assertEqual(tue["course_title"], "Clinical Ward Round")
        self.assertEqual(
            tue["lecturer"],
            "Peter A. Kalubi, Samuel Jjunju, Musa Kayondo, Felix Oyania",
        )
        self.assertEqual(tue["room"], "OBG Ward")

        wed = by_day["Wednesday"]
        self.assertEqual(wed["course_title"], "Clinical Ward Round")
        self.assertEqual(wed["lecturer"], "Samuel Jjunju")
        self.assertEqual(wed["room"], "Wards")

    def test_canonical_hash_and_release_id(self) -> None:
        e1 = {"natural_key": "BIT I|CSC1101|Monday|08:00", "course_code": "CSC1101", "room": "LT1"}
        e2 = {"natural_key": "BIT I|MTH1102|Tuesday|10:00", "course_code": "MTH1102", "room": "LT2"}
        e1_reordered = {"room": "LT1", "course_code": "CSC1101", "natural_key": "BIT I|CSC1101|Monday|08:00"}

        h1 = sync.compute_entries_hash([e1, e2])
        h2 = sync.compute_entries_hash([e2, e1_reordered])
        self.assertTrue(h1.startswith("sha256:"))
        self.assertEqual(h1, h2)

        e2_edited = dict(e2, room="PLT")
        self.assertNotEqual(h1, sync.compute_entries_hash([e1, e2_edited]))

        draft_id = sync.build_release_id(
            {"academic_year": "2026/2027", "semester": "Semester 1", "is_final": False, "draft_number": 3},
            h1,
        )
        final_id = sync.build_release_id(
            {"academic_year": "2026/2027", "semester": "Semester 2", "is_final": True, "draft_number": None},
            h1,
        )
        short = h1.removeprefix("sha256:")[:10]
        self.assertEqual(draft_id, f"2026-2027_semester1_draft3_{short}")
        self.assertEqual(final_id, f"2026-2027_semester2_final_{short}")

    def test_benign_placeholders_and_teaching_telemetry(self) -> None:
        for placeholder in ("", "  ", "-", "—", "FREE", "Break", "LUNCH", "TBD", "TBA", "N/A", "Vacant", "No classes"):
            self.assertTrue(sync._is_benign_empty_cell(placeholder), f"Expected benign: {placeholder!r}")
        for meaningful in ("CSC1101 Programming", "Unstructured notice text", "Check department board"):
            self.assertFalse(sync._is_benign_empty_cell(meaningful), f"Expected meaningful: {meaningful!r}")

        html_doc = """
        <html><head><title>2026/2027 SEMESTER I DRAFT 1 TEACHING TIMETABLE</title></head>
        <body><h1>2026/2027 SEMESTER I DRAFT 1 TEACHING TIMETABLE</h1>
        <table><caption>BIT I</caption>
          <tr><th>Time</th><th>Monday</th><th>Tuesday</th><th>Wednesday</th></tr>
          <tr>
            <td>08:00-10:00</td>
            <td>CSC1101<br>Programming<br>Dr. Kato<br>LT1</td>
            <td>FREE</td>
            <td>Mystery unparseable cell text</td>
          </tr>
          <tr>
            <td>14:00-12:00</td>
            <td>MTH1102<br>Calculus<br>Dr. B<br>LT2</td>
            <td>-</td>
            <td>BREAK</td>
          </tr>
        </table></body></html>
        """
        parsed = sync.parse_teaching_html(html_doc)
        self.assertEqual(len(parsed.entries), 2)
        self.assertEqual(parsed.non_empty_cells, 3)
        self.assertEqual(parsed.unparsed_cells, 1)
        self.assertEqual(len(parsed.unparsed_samples), 1)
        self.assertIn("Mystery unparseable cell text", parsed.unparsed_samples[0])
        self.assertEqual(parsed.invalid_time_ranges, 1)

    def test_draft_monotonic_regression_guard_and_unnumbered_draft_preservation(self) -> None:
        entries = [
            {
                "natural_key": f"BIT I|CSC{1100 + i}|Monday|08:00",
                "program_group": "BIT I",
                "course_code": f"CSC{1100 + i}",
                "day": "Monday",
                "start_time": "08:00",
                "end_time": "10:00",
                "room": "LT1",
            }
            for i in range(10)
        ]
        existing_meta = {
            "version_label": "Draft 2",
            "status": "Draft",
            "is_final": False,
            "draft_number": 2,
            "academic_year": "2026/2027",
            "semester": "Semester 1",
            "total_sessions": 10,
            "last_updated": 1800000000000,
        }

        # Same-term Draft 2 -> Draft 1 must be blocked
        regressed = sync.TeachingParseResult(
            status="DRAFT",
            draft_number=1,
            academic_year="2026/2027",
            semester_number=1,
            version_label="2026/2027 Semester I Draft 1",
            entries=entries,
        )
        _, _, changed_reg, notes_reg = sync.evaluate_teaching_update(
            existing_meta, entries, regressed, allow_shrink=True, now_ms=1801000000000
        )
        self.assertFalse(changed_reg)
        self.assertTrue(any("Blocked draft regression" in n for n in notes_reg))

        # Unnumbered draft on same term keeps existing draft_number (2) instead of resetting to 1
        updated_entries = [dict(e) for e in entries]
        updated_entries[0]["room"] = "PLT"
        unnumbered = sync.TeachingParseResult(
            status="DRAFT",
            draft_number=None,
            academic_year="2026/2027",
            semester_number=1,
            version_label="2026/2027 Semester I Provisional Teaching Timetable",
            entries=updated_entries,
        )
        new_meta, _, changed_un, _ = sync.evaluate_teaching_update(
            existing_meta, entries, unnumbered, allow_shrink=True, now_ms=1802000000000
        )
        self.assertTrue(changed_un)
        self.assertEqual(new_meta["draft_number"], 2)
        self.assertEqual(new_meta["version_label"], "Draft 2")
        self.assertEqual(new_meta["schema_version"], 1)
        self.assertTrue(new_meta["content_hash"].startswith("sha256:"))
        self.assertIn("2026-2027_semester1_draft2_", new_meta["release_id"])

        # Re-evaluating the exact same release is a semantic no-op despite differing metadata fields
        _, _, changed_noop, _ = sync.evaluate_teaching_update(
            new_meta, updated_entries, unnumbered, allow_shrink=True, now_ms=1803000000000
        )
        self.assertFalse(changed_noop)

    def test_compute_teaching_diff_tracks_cohorts_and_drops(self) -> None:
        existing = [
            {"natural_key": f"BIT I|CSC10{i}|Monday|08:00", "program_group": "BIT I", "course_code": f"CSC10{i}", "day": "Monday", "start_time": "08:00", "end_time": "10:00", "room": "LT1"}
            for i in range(6)
        ] + [
            {"natural_key": "BCS I|CSC200|Tuesday|08:00", "program_group": "BCS I", "course_code": "CSC200", "day": "Tuesday", "start_time": "08:00", "end_time": "10:00", "room": "LT2"}
        ]
        incoming = [
            dict(existing[0], room="PLT"),  # modified
            existing[1],
            existing[2],
            existing[3],  # BIT I dropped from 6 -> 4 (33% drop, 2 lost)
            {"natural_key": "BSE I|SWE300|Wednesday|08:00", "program_group": "BSE I", "course_code": "SWE300", "day": "Wednesday", "start_time": "08:00", "end_time": "10:00", "room": "LAB1"},
        ]
        diff = sync.compute_teaching_diff(existing, incoming)
        self.assertEqual(diff["added_count"], 1)
        self.assertEqual(diff["removed_count"], 3)
        self.assertEqual(diff["changed_count"], 1)
        self.assertEqual(diff["field_changes"], {"room": 1})
        self.assertEqual(diff["cohorts_added"], ["BSE I"])
        self.assertEqual(diff["cohorts_removed"], ["BCS I"])
        self.assertEqual(len(diff["cohort_drops"]), 1)
        self.assertEqual(diff["cohort_drops"][0]["cohort"], "BIT I")
        self.assertTrue(diff["sample_changes"])

    def test_classify_release_risk_green_yellow_red_and_unchanged(self) -> None:
        base_meta = {
            "academic_year": "2026/2027",
            "semester": "Semester 1",
            "is_final": False,
            "draft_number": 1,
        }
        clean_draft = sync.TeachingParseResult(
            status="DRAFT",
            draft_number=2,
            academic_year="2026/2027",
            semester_number=1,
            non_empty_cells=100,
            unparsed_cells=0,
            invalid_time_ranges=0,
        )
        small_diff = {
            "existing_total": 100,
            "incoming_total": 102,
            "added_count": 2,
            "removed_count": 0,
            "changed_count": 1,
            "total_changed": 3,
            "change_ratio": 0.03,
            "cohorts_added": [],
            "cohorts_removed": [],
            "cohort_drops": [],
        }

        # UNCHANGED
        tier, reasons = sync.classify_release_risk(
            base_meta, clean_draft, None, False, False, [], []
        )
        self.assertEqual((tier, reasons), ("UNCHANGED", []))

        # GREEN
        tier, _ = sync.classify_release_risk(
            base_meta, clean_draft, small_diff, False, True, [], []
        )
        self.assertEqual(tier, "GREEN")

        # YELLOW cases
        yellow_cases = [
            # Term rollover
            (
                dict(base_meta, is_final=True, draft_number=None),
                sync.TeachingParseResult(status="DRAFT", draft_number=1, academic_year="2026/2027", semester_number=2, non_empty_cells=50),
                small_diff, False, True, [], [],
            ),
            # Unnumbered draft over Draft 2
            (
                dict(base_meta, draft_number=2),
                sync.TeachingParseResult(status="DRAFT", draft_number=None, academic_year="2026/2027", semester_number=1, non_empty_cells=50),
                small_diff, False, True, [], [],
            ),
            # Cohort removed
            (
                base_meta, clean_draft,
                dict(small_diff, cohorts_removed=["BCS I"]), False, True, [], [],
            ),
            # Cohort drop >20%
            (
                base_meta, clean_draft,
                dict(small_diff, cohort_drops=[{"cohort": "BIT I", "before": 10, "after": 7, "drop_ratio": 0.3}]), False, True, [], [],
            ),
            # Total diff >= 15%
            (
                base_meta, clean_draft,
                dict(small_diff, total_changed=15, change_ratio=0.15), False, True, [], [],
            ),
            # Unparsed <= 10%
            (
                base_meta,
                sync.TeachingParseResult(status="DRAFT", draft_number=2, academic_year="2026/2027", semester_number=1, non_empty_cells=100, unparsed_cells=5),
                small_diff, False, True, [], [],
            ),
            # Monitoring cross-check mismatch
            (
                base_meta, clean_draft, small_diff, True, False,
                ["Cross-check warning: monitoring team exam bounds differ"], [],
            ),
            # Outlier date repair
            (
                base_meta, clean_draft, small_diff, True, False, [],
                ["Repaired outlier year 2023-12-10 -> 2026-12-10"],
            ),
        ]
        for idx, case in enumerate(yellow_cases):
            tier, reasons = sync.classify_release_risk(*case)
            self.assertEqual(tier, "YELLOW", f"Case {idx} expected YELLOW, got {tier}: {reasons}")

        # RED cases
        red_cases = [
            # Draft regression
            (base_meta, clean_draft, None, False, False, ["Blocked draft regression for 2026/2027 Semester 1: Draft 2 -> Draft 1."], [], False),
            # FINAL -> DRAFT block
            (base_meta, clean_draft, None, False, False, ["Preserved FINAL teaching timetable; blocked incoming DRAFT scrape."], [], False),
            # Duplicate natural_key
            (base_meta, clean_draft, None, False, False, ["Rejected teaching scrape containing empty or duplicate natural_key values."], [], False),
            # Collapsed scrape
            (base_meta, clean_draft, None, False, False, ["Rejected collapsed teaching scrape (4 entries < minimum 100)."], [], False),
            # Schema abort
            (base_meta, clean_draft, None, False, False, [], [], True),
            # Unparsed ratio > 10%
            (
                base_meta,
                sync.TeachingParseResult(status="DRAFT", draft_number=2, academic_year="2026/2027", semester_number=1, non_empty_cells=100, unparsed_cells=11),
                small_diff, False, True, [], [], False,
            ),
            # Invalid time ranges > 5%
            (
                base_meta,
                sync.TeachingParseResult(status="DRAFT", draft_number=2, academic_year="2026/2027", semester_number=1, non_empty_cells=100, invalid_time_ranges=6),
                small_diff, False, True, [], [], False,
            ),
        ]
        for idx, case in enumerate(red_cases):
            tier, reasons = sync.classify_release_risk(*case)
            self.assertEqual(tier, "RED", f"Case {idx} expected RED, got {tier}: {reasons}")

    def test_cli_decision_file_outputs_risk_hash_release_id_and_diff(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            tmp_path = Path(tmp)
            assets = tmp_path / "assets"
            assets.mkdir()
            synced_fixture_cal, _, _ = sync.merge_uganda_holidays_into_calendar(sample_calendar(), now_ms=1796947200000)
            (assets / "academic_calendar.json").write_text(
                json.dumps(synced_fixture_cal, indent=2), encoding="utf-8"
            )
            # Start from 10 sessions in Draft 1
            base_entries = [
                {
                    "natural_key": f"CVE I|CVE{1100 + i}|Monday|08:00",
                    "program_group": "CVE I",
                    "day": "Monday",
                    "time_slot": "08:00-10:00",
                    "start_time": "08:00",
                    "end_time": "10:00",
                    "course_code": f"CVE{1100 + i}",
                    "course_title": "Structural Analysis",
                    "session_type": "THEORY",
                    "lecturer": "Dr. Okello",
                    "room": "LT1",
                    "shared_with": [],
                }
                for i in range(10)
            ]
            base_meta = {
                "version_label": "Draft 1",
                "status": "Draft",
                "is_final": False,
                "draft_number": 1,
                "academic_year": "2026/2027",
                "semester": "Semester 1",
                "total_sessions": 10,
                "last_updated": 1800000000000,
            }
            (assets / "timetable_export.json").write_text(json.dumps(base_entries), encoding="utf-8")
            (assets / "timetable_metadata.json").write_text(json.dumps(base_meta), encoding="utf-8")

            root_fixture = tmp_path / "root.html"
            root_fixture.write_text('<a href="index_teaching.html">Teaching</a>', encoding="utf-8")

            # Change only 1 room out of 10 (10% churn < 15%), advance Draft 1 -> Draft 2 => GREEN
            rows = ["<tr><th>Time</th><th>Monday</th></tr>"]
            for i in range(10):
                room = "PLT" if i == 0 else "LT1"
                rows.append(
                    f"<tr><td>08:00-10:00</td><td>CVE{1100 + i}<br>Structural Analysis<br>THEORY<br>Dr. Okello<br>{room}</td></tr>"
                )
            teaching_fixture = tmp_path / "teaching.html"
            teaching_fixture.write_text(
                f"<html><head><title>2026/2027 SEMESTER I DRAFT 2 TEACHING TIMETABLE</title></head>"
                f"<body><h1>2026/2027 SEMESTER I DRAFT 2 TEACHING TIMETABLE</h1>"
                f"<table><caption>CVE I</caption>{''.join(rows)}</table></body></html>",
                encoding="utf-8",
            )
            summary_file = tmp_path / "summary.md"
            decision_file = tmp_path / "decision.json"

            rc = sync.main([
                "--assets-dir", str(assets),
                "--root-file", str(root_fixture),
                "--teaching-file", str(teaching_fixture),
                "--allow-shrink",
                "--dry-run",
                "--summary-file", str(summary_file),
                "--decision-file", str(decision_file),
            ])
            self.assertEqual(rc, 0)
            decision = json.loads(decision_file.read_text(encoding="utf-8"))
            self.assertEqual(decision["risk_tier"], "GREEN")
            self.assertTrue(decision["content_hash"].startswith("sha256:"))
            self.assertTrue(decision["bundle_sha256"].startswith("sha256:"))
            self.assertIn("2026-2027_semester1_draft2_", decision["release_id"])
            self.assertEqual(decision["diff"]["changed_count"], 1)
            self.assertEqual(decision["diff"]["existing_total"], 10)
            self.assertEqual(decision["diff"]["incoming_total"], 10)
            self.assertIn("Release decision | **`GREEN`**", summary_file.read_text(encoding="utf-8"))
            self.assertIn("Teaching Diff Summary", summary_file.read_text(encoding="utf-8"))

            # Verify bundle_sha256 matches the exact raw file bytes written when not dry-run
            real_rc = sync.main([
                "--assets-dir", str(assets),
                "--root-file", str(root_fixture),
                "--teaching-file", str(teaching_fixture),
                "--allow-shrink",
                "--decision-file", str(decision_file),
            ])
            self.assertEqual(real_rc, 0)
            import hashlib
            written_bytes = (assets / "timetable_export.json").read_bytes()
            expected_sha = "sha256:" + hashlib.sha256(written_bytes).hexdigest()
            written_meta = json.loads((assets / "timetable_metadata.json").read_text(encoding="utf-8"))
            self.assertEqual(written_meta["bundle_sha256"], expected_sha)
            self.assertEqual(json.loads(decision_file.read_text(encoding="utf-8"))["bundle_sha256"], expected_sha)

    def test_uganda_holiday_sync_and_easter_computation(self) -> None:
        import datetime as dt

        self.assertEqual(sync.compute_easter_sunday(2026), dt.date(2026, 4, 5))
        self.assertEqual(sync.compute_easter_sunday(2027), dt.date(2027, 3, 28))

        base_cal = sample_calendar()
        base_cal["milestones"].append({
            "id": "custom_independence",
            "title": "Independence Day (Custom)",
            "description": "Existing confirmed holiday entry.",
            "date_display": "Oct 9, 2026",
            "start_date": "2026-10-09",
            "end_date": "2026-10-09",
            "phase": "HOLIDAY",
            "category": "HOLIDAY",
            "status": "CONFIRMED",
            "is_holiday": True,
        })

        merged, changed, notes = sync.merge_uganda_holidays_into_calendar(base_cal, now_ms=1799000000000)
        self.assertTrue(changed)
        self.assertTrue(notes and "auto-synced uganda public holiday" in notes[0].lower())

        by_id = {m["id"]: m for m in merged["milestones"]}
        # Existing confirmed overlapping holiday is preserved and not duplicated
        self.assertIn("custom_independence", by_id)
        self.assertNotIn("independence_day", by_id)
        # In-semester holidays are added
        for expected_id in (
            "nrm_liberation_day",
            "janani_luwum_day",
            "womens_day",
            "eid_al_fitr_2027",
            "easter_break",
            "labour_day",
            "eid_al_adha_2027",
        ):
            self.assertIn(expected_id, by_id)
        # Out-of-semester statutory holidays are skipped
        for skipped_id in ("christmas_day", "boxing_day", "new_years_day", "martyrs_day", "heroes_day"):
            self.assertNotIn(skipped_id, by_id)

        # Idempotent on re-run
        merged_again, changed_again, notes_again = sync.merge_uganda_holidays_into_calendar(
            merged, now_ms=1799000001000
        )
        self.assertFalse(changed_again)
        self.assertEqual(notes_again, [])
        self.assertEqual(merged_again["milestones"], merged["milestones"])

    def test_validate_calendar_schema_rejects_duplicates_bad_teaching_start_and_exam_drift(self) -> None:
        cal = sample_calendar()
        # Duplicate milestone id
        cal["milestones"].append(dict(cal["milestones"][0]))
        # teaching_start_date outside semester window
        cal["semesters"][0]["teaching_start_date"] = "2026-08-01"
        # Invalid category and status
        cal["milestones"][1]["category"] = "BOGUS_CATEGORY"
        cal["milestones"][1]["status"] = "MAYBE"
        # FINAL exam milestone date drift
        cal["milestones"][0]["end_date"] = "2026-12-10"

        errors = sync.validate_calendar_schema(cal)
        joined = "\n".join(errors)
        self.assertIn("duplicate id 'sem1_exams'", joined)
        self.assertIn("teaching_start_date outside", joined)
        self.assertIn("invalid category 'BOGUS_CATEGORY'", joined)
        self.assertIn("invalid status 'MAYBE'", joined)
        self.assertIn("does not match FINAL semester exam bounds", joined)

    def test_committed_academic_calendar_is_valid_and_holiday_synced(self) -> None:
        cal_path = Path(__file__).resolve().parents[2] / "app" / "src" / "main" / "assets" / "academic_calendar.json"
        cal = json.loads(cal_path.read_text(encoding="utf-8"))
        self.assertEqual(sync.validate_calendar_schema(cal), [])
        _, changed, notes = sync.merge_uganda_holidays_into_calendar(cal)
        self.assertFalse(changed, f"Committed calendar missing holidays: {notes}")


if __name__ == "__main__":
    unittest.main()
