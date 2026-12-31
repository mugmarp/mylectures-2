#!/usr/bin/env python3
"""
Synchronize MUST timetable and academic calendar JSON assets from
https://timetable.must.ac.ug/ using Python's standard library only.

Handles known live portal quirks documented in
docs/ACADEMIC_CALENDAR_AND_EXAM_PLAN.md:
  - Strips HTML comments before link discovery (inactive links are commented out).
  - Tolerates duplicate <body> tags, unclosed <a>/<strong> tags, and uneven
    colspan/rowspan tables.
  - Treats missing, empty, "#", "javascript:", or off-origin links, HTTP errors,
    empty bodies, and zero-table pages as NOT_PUBLISHED without overwriting
    valid committed assets.
  - Detects FINAL vs DRAFT versions from page headings; never downgrades a FINAL
    examination or teaching schedule to DRAFT/NOT_PUBLISHED.
  - Repairs outlier header years (e.g. "Thursday ,10th December 2023" between
    9 Dec 2026 and 11 Dec 2026) using the modal/academic year across the row.
  - Cross-checks index_end_of_semseter.html against
    index_examination_monitoring_team.html and warns on date mismatches.
  - Keeps runs idempotent: only updates JSON files and bumps last_updated when
    semantic data changes.

Usage:
    python3 tools/sync_must_portal.py --assets-dir app/src/main/assets [--dry-run]
"""
from __future__ import annotations

import argparse
import calendar as py_calendar
import datetime as dt
import gzip
import hashlib
import html
import io
import json
import os
import re
import sys
import tempfile
import time
import urllib.error
import urllib.parse
import urllib.request
from collections import Counter
from dataclasses import dataclass, field
from html.parser import HTMLParser
from pathlib import Path
from typing import Any

PORTAL_BASE_URL = "https://timetable.must.ac.ug/"
PORTAL_HOST = "timetable.must.ac.ug"
DEFAULT_TEACHING_URL = urllib.parse.urljoin(PORTAL_BASE_URL, "index_teaching.html")
DEFAULT_EXAM_URL = urllib.parse.urljoin(PORTAL_BASE_URL, "index_end_of_semseter.html")
DEFAULT_MONITORING_URL = urllib.parse.urljoin(
    PORTAL_BASE_URL, "index_examination_monitoring_team.html"
)
DEFAULT_ASSETS_DIR = Path(__file__).resolve().parent.parent / "app" / "src" / "main" / "assets"

USER_AGENT = "Lectures-Android-PortalSync/1.0 (+https://github.com/mugmarp/mylectures-2)"
MAX_HTML_BYTES = 10 * 1024 * 1024  # 10 MB per portal page
HTTP_TIMEOUT_SECONDS = 30

ALLOWED_EXAM_STATUSES = {"NOT_PUBLISHED", "DRAFT", "FINAL"}
ALLOWED_PHASES = {"ORIENTATION", "TEACHING", "MID_SEM_TESTS", "REVISION", "EXAMINATIONS", "RECESS"}
ALLOWED_MILESTONE_CATEGORIES = {"ACADEMIC", "HOLIDAY", "BREAK", "DEADLINE", "CEREMONY", "ASSESSMENT"}
ALLOWED_MILESTONE_STATUSES = {"CONFIRMED", "TENTATIVE", "PROVISIONAL"}

# Known provisional Islamic holiday dates in Uganda (require moon-sighting confirmation).
PROVISIONAL_UGANDA_LUNAR_HOLIDAYS: tuple[tuple[str, str, str, str], ...] = (
    ("eid_al_fitr_2026", "Eid al-Fitr (Public Holiday)", "2026-03-20", "Estimated public holiday date; subject to official moon-sighting confirmation."),
    ("eid_al_adha_2026", "Eid al-Adha (Public Holiday)", "2026-05-28", "Estimated public holiday date; subject to official moon-sighting confirmation."),
    ("eid_al_fitr_2027", "Eid al-Fitr (Public Holiday)", "2027-03-10", "Estimated public holiday date; subject to official moon-sighting confirmation."),
    ("eid_al_adha_2027", "Eid al-Adha (Public Holiday)", "2027-05-17", "Estimated public holiday date subject to moon sighting."),
)

MONTH_MAP = {
    "jan": 1, "january": 1,
    "feb": 2, "february": 2,
    "mar": 3, "march": 3,
    "apr": 4, "april": 4,
    "may": 5,
    "jun": 6, "june": 6,
    "jul": 7, "july": 7,
    "aug": 8, "august": 8,
    "sep": 9, "sept": 9, "september": 9,
    "oct": 10, "october": 10,
    "nov": 11, "november": 11,
    "dec": 12, "december": 12,
}

DAY_NAMES = ("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday")
DAY_LOOKUP = {name.lower(): name for name in DAY_NAMES}
DAY_LOOKUP.update({
    "mon": "Monday", "tue": "Tuesday", "tues": "Tuesday", "wed": "Wednesday",
    "thu": "Thursday", "thur": "Thursday", "thurs": "Thursday",
    "fri": "Friday", "sat": "Saturday", "sun": "Sunday",
})

ROMAN_SEM_MAP = {"I": 1, "1": 1, "FIRST": 1, "II": 2, "2": 2, "SECOND": 2}

COURSE_CODE_RE = re.compile(
    r"\b([A-Z]{2,5}\s?\d{3,5}[A-Z]?(?:\s*/\s*[A-Z]{2,5}\s?\d{3,5}[A-Z]?)*)\b"
)
SPECIAL_SESSION_CODES: tuple[tuple[re.Pattern[str], str], ...] = (
    (re.compile(r"\bBM-REP\b", re.IGNORECASE), "BM-REP"),
    (re.compile(r"\bGRAND\s+ROUND\b", re.IGNORECASE), "GRAND"),
    (re.compile(r"\bCLINICAL\s*/\s*WARD\s+TIME\b", re.IGNORECASE), "CLINICAL"),
    (re.compile(r"\bMLS\s+LAB\s+PLACEMENT\b", re.IGNORECASE), "MLS"),
    (re.compile(r"\bSIMULATION\b", re.IGNORECASE), "SIMULATION"),
    (re.compile(r"\bMUCOSA\b", re.IGNORECASE), "MUCOSA"),
)
TIME_RANGE_RE = re.compile(
    r"(\d{1,2})\s*[:.]\s*(\d{2})\s*[-–—to]+\s*(\d{1,2})\s*[:.]\s*(\d{2})",
    re.IGNORECASE,
)
ACAD_YEAR_RE = re.compile(r"(20\d{2})\s*/\s*(20\d{2})")
SEMESTER_RE = re.compile(
    r"\b(?:SEMESTER|SEM)\s*(II|I|1|2|FIRST|SECOND)\b",
    re.IGNORECASE,
)
DRAFT_RE = re.compile(
    r"\b(DRAFT|PROVISIONAL|TENTATIVE)(?:\s*(?:NO\.?|NUMBER|#)?\s*(\d+))?\b",
    re.IGNORECASE,
)
DATE_TOKEN_RE = re.compile(
    r"(?:(Monday|Tuesday|Wednesday|Thursday|Friday|Saturday|Sunday)\s*,?\s*)?"
    r"(\d{1,2})(?:st|nd|rd|th)?\s+"
    r"(January|February|March|April|May|June|July|August|September|Sept|October|November|December|"
    r"Jan|Feb|Mar|Apr|Jun|Jul|Aug|Sep|Oct|Nov|Dec)\.?\s*,?\s*"
    r"(20\d{2})",
    re.IGNORECASE,
)
HTML_COMMENT_RE = re.compile(r"<!--.*?-->", re.DOTALL)
WHITESPACE_RE = re.compile(r"\s+")


def strip_html_comments(raw_html: str) -> str:
    """Remove HTML comments so disabled links/headings are never parsed."""
    return HTML_COMMENT_RE.sub(" ", raw_html)


def clean_text(value: str) -> str:
    return WHITESPACE_RE.sub(" ", html.unescape(value or "")).strip()


def clean_cell_text(value: str) -> str:
    """Normalize inline whitespace inside each line while preserving line breaks."""
    raw = html.unescape(value or "")
    lines = [
        re.sub(r"[ \t\f\v]+", " ", part).strip()
        for part in re.split(r"[\r\n]+", raw)
    ]
    return "\n".join(line for line in lines if line)


def sanitize_natural_key_part(value: str) -> str:
    """Replace Firestore-forbidden path separators and key delimiters in natural_key segments."""
    return re.sub(r"[/\\|]", "_", clean_text(value))


PRESERVED_ACRONYMS = {
    "MUST", "CVE", "MBA", "BCS", "BIT", "BSE", "EEE", "BME", "PEEM", "MIE",
    "MBR", "PHA", "BNS", "MLS", "BSP", "PHS", "DCM", "DEM", "DCAM", "DLT",
    "BPCD", "BGWH", "IT", "ICT", "PG", "UG", "LT", "LAB", "I", "II", "III",
    "IV", "V", "VI", "VII", "VIII", "IX", "X",
}
MINOR_TITLE_WORDS = {"of", "and", "for", "in", "to", "the", "at", "on", "by"}


def smart_title_case(text: str) -> str:
    """Convert ALL-CAPS portal labels to readable title case while preserving acronyms & Roman numerals."""
    if not text or not text.isupper():
        return text

    def _convert_token(token: str, is_first: bool) -> str:
        if not token:
            return token
        parts = re.split(r"([/\-()&,:;])", token)
        out: list[str] = []
        for idx, part in enumerate(parts):
            if not part or re.fullmatch(r"[/\-()&,:;]", part):
                out.append(part)
                continue
            upper = part.upper()
            if upper in PRESERVED_ACRONYMS or re.fullmatch(r"\d+(?:ST|ND|RD|TH)?", upper):
                out.append(upper if upper in PRESERVED_ACRONYMS else part.lower())
            elif not is_first and idx == 0 and part.lower() in MINOR_TITLE_WORDS:
                out.append(part.lower())
            else:
                out.append(part.capitalize())
        return "".join(out)

    words = text.split()
    return " ".join(_convert_token(w, i == 0) for i, w in enumerate(words))


def normalize_url(href: str | None, base_url: str = PORTAL_BASE_URL) -> str | None:
    """Resolve href safely against base_url, rejecting #, empty, JS, and off-origin links."""
    if not href:
        return None
    raw = href.strip()
    if not raw or raw.startswith("#"):
        return None
    lowered = raw.lower()
    if lowered.startswith(("javascript:", "mailto:", "tel:", "data:")):
        return None
    resolved = urllib.parse.urljoin(base_url, raw)
    parsed = urllib.parse.urlparse(resolved)
    if parsed.scheme not in ("https", "http"):
        return None
    if parsed.hostname and parsed.hostname.lower() != PORTAL_HOST:
        return None
    # Reject anchor-only redirects back to the exact portal root
    if parsed.path in ("", "/") and parsed.fragment:
        return None
    if parsed.scheme == "http" and parsed.hostname and parsed.hostname.lower() == PORTAL_HOST:
        resolved = urllib.parse.urlunparse(parsed._replace(scheme="https"))
    return resolved


# ---------------------------------------------------------------------------
# Tolerant HTML parsing helpers
# ---------------------------------------------------------------------------

class LinkExtractor(HTMLParser):
    """Extract (href, visible_text) pairs tolerating unclosed <a>/<strong> tags."""

    def __init__(self) -> None:
        super().__init__(convert_charrefs=True)
        self.links: list[tuple[str, str]] = []
        self._current_href: str | None = None
        self._text_parts: list[str] = []
        self._in_ignored = 0

    def _flush(self) -> None:
        if self._current_href is not None:
            self.links.append((self._current_href, clean_text(" ".join(self._text_parts))))
        self._current_href = None
        self._text_parts = []

    def handle_starttag(self, tag: str, attrs: list[tuple[str, str | None]]) -> None:
        t = tag.lower()
        if t in ("script", "style"):
            self._in_ignored += 1
            return
        if self._in_ignored > 0:
            return
        if t == "a":
            # Flush an unclosed prior <a> tag before opening a new one.
            self._flush()
            attr_map = {k.lower(): (v or "") for k, v in attrs}
            self._current_href = attr_map.get("href", "")
            self._text_parts = []

    def handle_endtag(self, tag: str) -> None:
        t = tag.lower()
        if t in ("script", "style"):
            if self._in_ignored > 0:
                self._in_ignored -= 1
            return
        if self._in_ignored > 0:
            return
        if t == "a":
            self._flush()

    def handle_data(self, data: str) -> None:
        if self._in_ignored > 0:
            return
        if self._current_href is not None:
            self._text_parts.append(data)

    def close(self) -> None:
        self._flush()
        super().close()


@dataclass
class HtmlCell:
    text: str
    is_header: bool = False
    colspan: int = 1
    rowspan: int = 1


@dataclass
class HtmlTable:
    caption: str = ""
    heading_before: str = ""
    rows: list[list[HtmlCell]] = field(default_factory=list)


class TolerantTableParser(HTMLParser):
    """
    Parse headings, title, and tables from messy FET/MUST timetable HTML.
    Handles duplicate <body>, unclosed inline tags, captions, and colspan/rowspan.
    """

    def __init__(self) -> None:
        super().__init__(convert_charrefs=True)
        self.title: str = ""
        self.headings: list[str] = []
        self.primary_headings: list[str] = []
        self.tables: list[HtmlTable] = []

        self._in_ignored = 0
        self._in_title = False
        self._title_parts: list[str] = []
        self._heading_tag: str | None = None
        self._heading_parts: list[str] = []
        self._last_heading: str = ""

        self._table_depth = 0
        self._current_table: HtmlTable | None = None
        self._in_caption = False
        self._caption_parts: list[str] = []
        self._current_row: list[HtmlCell] | None = None
        self._current_cell: HtmlCell | None = None
        self._cell_parts: list[str] = []

    def _safe_span(self, value: str | None) -> int:
        if not value:
            return 1
        try:
            n = int(value.strip())
            return max(1, min(n, 32))
        except ValueError:
            return 1

    def _close_cell(self) -> None:
        if self._current_cell is not None and self._current_row is not None:
            self._current_cell.text = clean_cell_text(" ".join(self._cell_parts))
            self._current_row.append(self._current_cell)
        self._current_cell = None
        self._cell_parts = []

    def _close_row(self) -> None:
        self._close_cell()
        if self._current_row is not None and self._current_table is not None:
            if any(c.text for c in self._current_row) or len(self._current_row) > 0:
                self._current_table.rows.append(self._current_row)
        self._current_row = None

    def _close_table(self) -> None:
        self._close_row()
        if self._current_table is not None:
            if self._current_table.rows:
                self.tables.append(self._current_table)
        self._current_table = None
        self._in_caption = False
        self._caption_parts = []

    def handle_starttag(self, tag: str, attrs: list[tuple[str, str | None]]) -> None:
        t = tag.lower()
        attr_map = {k.lower(): (v or "") for k, v in attrs}

        if t in ("script", "style"):
            self._in_ignored += 1
            return
        if self._in_ignored > 0:
            return

        if t == "title":
            self._in_title = True
            self._title_parts = []
            return

        if t in ("h1", "h2", "h3", "h4") and self._table_depth == 0:
            self._heading_tag = t
            self._heading_parts = []
            return

        if t == "table":
            if self._table_depth == 0:
                self._current_table = HtmlTable(heading_before=self._last_heading)
            self._table_depth += 1
            return

        if self._table_depth == 1 and self._current_table is not None:
            if t == "caption":
                self._in_caption = True
                self._caption_parts = []
            elif t == "tr":
                self._close_row()
                self._current_row = []
            elif t in ("th", "td"):
                if self._current_row is None:
                    self._current_row = []
                self._close_cell()
                self._current_cell = HtmlCell(
                    text="",
                    is_header=(t == "th"),
                    colspan=self._safe_span(attr_map.get("colspan")),
                    rowspan=self._safe_span(attr_map.get("rowspan")),
                )
                self._cell_parts = []
            elif t == "hr" and self._current_cell is not None:
                self._cell_parts.append("\n---\n")
            elif t in ("br", "p", "div") and self._current_cell is not None:
                self._cell_parts.append("\n")
        elif self._table_depth > 1 and self._current_cell is not None:
            if t == "hr":
                self._cell_parts.append("\n---\n")
            elif t in ("br", "tr", "p", "div"):
                self._cell_parts.append("\n")

    def handle_endtag(self, tag: str) -> None:
        t = tag.lower()
        if t in ("script", "style"):
            if self._in_ignored > 0:
                self._in_ignored -= 1
            return
        if self._in_ignored > 0:
            return

        if t == "title" and self._in_title:
            self._in_title = False
            self.title = clean_text(" ".join(self._title_parts))
            return

        if t == self._heading_tag:
            text = clean_text(" ".join(self._heading_parts))
            if text:
                self.headings.append(text)
                if t in ("h1", "h2"):
                    self.primary_headings.append(text)
                self._last_heading = text
            self._heading_tag = None
            self._heading_parts = []
            return

        if t == "table" and self._table_depth > 0:
            self._table_depth -= 1
            if self._table_depth == 0:
                self._close_table()
            return

        if self._table_depth == 1:
            if t == "caption" and self._in_caption and self._current_table is not None:
                self._in_caption = False
                self._current_table.caption = clean_text(" ".join(self._caption_parts))
            elif t in ("th", "td"):
                self._close_cell()
            elif t == "tr":
                self._close_row()

    def handle_data(self, data: str) -> None:
        if self._in_ignored > 0:
            return
        if self._in_title:
            self._title_parts.append(data)
        elif self._heading_tag is not None:
            self._heading_parts.append(data)
        elif self._in_caption:
            self._caption_parts.append(data)
        elif self._current_cell is not None:
            self._cell_parts.append(data)

    def close(self) -> None:
        self._close_table()
        super().close()


def expand_table_grid(rows: list[list[HtmlCell]]) -> list[list[HtmlCell]]:
    """Expand colspan/rowspan into a rectangular-ish 2D grid tolerating jagged rows."""
    grid: list[list[HtmlCell | None]] = []
    for r_idx, row in enumerate(rows):
        while len(grid) <= r_idx:
            grid.append([])
        c_idx = 0
        for cell in row:
            while c_idx < len(grid[r_idx]) and grid[r_idx][c_idx] is not None:
                c_idx += 1
            for dr in range(cell.rowspan):
                target_r = r_idx + dr
                while len(grid) <= target_r:
                    grid.append([])
                for dc in range(cell.colspan):
                    target_c = c_idx + dc
                    while len(grid[target_r]) <= target_c:
                        grid[target_r].append(None)
                    if grid[target_r][target_c] is None:
                        grid[target_r][target_c] = cell
            c_idx += cell.colspan
    return [
        [c if c is not None else HtmlCell(text="") for c in r]
        for r in grid
    ]


# ---------------------------------------------------------------------------
# Metadata & date parsing
# ---------------------------------------------------------------------------

@dataclass
class PageMetadata:
    academic_year: str | None = None
    semester_number: int | None = None
    version_status: str = "NOT_PUBLISHED"  # FINAL | DRAFT | NOT_PUBLISHED
    draft_number: int | None = None
    version_label: str = ""


@dataclass
class ExamParseResult:
    status: str = "NOT_PUBLISHED"  # FINAL | DRAFT | NOT_PUBLISHED
    academic_year: str | None = None
    semester_number: int | None = None
    exam_start: str | None = None
    exam_end: str | None = None
    version_label: str = ""
    table_count: int = 0
    date_count: int = 0
    repairs: list[str] = field(default_factory=list)
    warnings: list[str] = field(default_factory=list)


@dataclass
class TeachingParseResult:
    status: str = "NOT_PUBLISHED"  # FINAL | DRAFT | NOT_PUBLISHED
    draft_number: int | None = None
    academic_year: str | None = None
    semester_number: int | None = None
    version_label: str = ""
    table_count: int = 0
    entries: list[dict[str, Any]] = field(default_factory=list)
    non_empty_cells: int = 0
    unparsed_cells: int = 0
    unparsed_samples: list[str] = field(default_factory=list)
    invalid_time_ranges: int = 0
    warnings: list[str] = field(default_factory=list)


@dataclass
class DiscoveredLinks:
    teaching_url: str = DEFAULT_TEACHING_URL
    exam_url: str | None = DEFAULT_EXAM_URL
    monitoring_url: str | None = DEFAULT_MONITORING_URL
    teaching_explicit: bool = False
    exam_explicit: bool = False
    monitoring_explicit: bool = False
    warnings: list[str] = field(default_factory=list)


def discover_portal_links(raw_html: str | None) -> DiscoveredLinks:
    """Discover teaching, exam, and monitoring URLs from portal root HTML."""
    result = DiscoveredLinks()
    if not raw_html or not raw_html.strip():
        result.warnings.append("Portal root HTML empty; using known default portal URLs.")
        return result

    cleaned = strip_html_comments(raw_html)
    parser = LinkExtractor()
    parser.feed(cleaned)
    parser.close()

    found_teaching: str | None = None
    found_exam: str | None = None
    found_monitoring: str | None = None

    # Pass 1: explicit URL paths first (immune to unclosed <a> tags bleeding adjacent label text)
    unmatched: list[tuple[str, str, str]] = []
    for raw_href, text in parser.links:
        url = normalize_url(raw_href)
        if not url:
            # Explicitly ignore missing/# links (common when exam drafts are unpublished)
            continue
        path_lower = urllib.parse.urlparse(url).path.lower()
        label_lower = text.lower()

        if "examination_monitoring" in path_lower:
            if not found_monitoring:
                found_monitoring = url
        elif (
            "index_end_of_semseter" in path_lower
            or "index_end_of_semester" in path_lower
            or ("end_of_sem" in path_lower and "room" not in path_lower)
        ):
            if not found_exam:
                found_exam = url
        elif "index_teaching" in path_lower:
            if not found_teaching:
                found_teaching = url
        else:
            unmatched.append((url, path_lower, label_lower))

    # Pass 2: fuzzy anchor text fallback for renamed portal filenames
    for url, path_lower, label_lower in unmatched:
        if "monitoring team" in label_lower or "invigilator" in label_lower:
            if not found_monitoring:
                found_monitoring = url
        elif (
            ("exam" in label_lower or "examination" in label_lower)
            and "room" not in label_lower
            and "room" not in path_lower
            and "monitoring" not in label_lower
            and "invigilat" not in label_lower
        ):
            if not found_exam:
                found_exam = url
        elif "teaching" in label_lower and "mba" not in path_lower and "room" not in path_lower:
            if not found_teaching:
                found_teaching = url

    if found_teaching:
        result.teaching_url = found_teaching
        result.teaching_explicit = True
    if found_exam:
        result.exam_url = found_exam
        result.exam_explicit = True
    else:
        # Root page exists without an active exam link (or only "#" / commented out)
        result.exam_url = None
        result.warnings.append("No active exam timetable link found on portal root (missing, '#', or commented out).")
    if found_monitoring:
        result.monitoring_url = found_monitoring
        result.monitoring_explicit = True
    else:
        result.monitoring_url = None

    return result


def parse_page_metadata(
    title: str,
    headings: list[str],
    tables: list[HtmlTable],
    primary_headings: list[str] | None = None,
) -> PageMetadata:
    """Detect academic year, semester number, and FINAL/DRAFT status from title and primary headings."""
    high_priority: list[str] = []
    if title:
        high_priority.append(title)
    if primary_headings is not None:
        high_priority.extend(primary_headings[:6])
    else:
        high_priority.extend(headings[:2])

    all_candidates: list[str] = list(high_priority)
    for h in headings[:12]:
        if h not in all_candidates:
            all_candidates.append(h)
    if tables:
        if tables[0].caption and tables[0].caption not in all_candidates:
            all_candidates.append(tables[0].caption)
        if tables[0].heading_before and tables[0].heading_before not in all_candidates:
            all_candidates.append(tables[0].heading_before)

    combined_all = " | ".join(all_candidates)
    meta = PageMetadata()

    year_match = ACAD_YEAR_RE.search(" | ".join(high_priority)) or ACAD_YEAR_RE.search(combined_all)
    if year_match:
        start_y, end_y = int(year_match.group(1)), int(year_match.group(2))
        if end_y == start_y + 1:
            meta.academic_year = f"{start_y}/{end_y}"

    sem_match = SEMESTER_RE.search(" | ".join(high_priority)) or SEMESTER_RE.search(combined_all)
    if sem_match:
        meta.semester_number = ROMAN_SEM_MAP.get(sem_match.group(1).upper())

    # Prefer explicit version label from title/h1/h2 mentioning timetable/exam/teaching
    for cand in high_priority + all_candidates:
        if re.search(r"timetable|examination|exam|teaching", cand, re.IGNORECASE):
            meta.version_label = cand.strip()
            break
    if not meta.version_label and all_candidates:
        meta.version_label = all_candidates[0].strip()

    # Classify version strictly from high-priority title/h1/h2 first so lower notice headings
    # (e.g., "Provisional room allocation below") cannot downgrade a FINAL timetable.
    primary_upper = " | ".join(high_priority).upper()
    fallback_upper = combined_all.upper()
    status_source = primary_upper if primary_upper.strip() else fallback_upper

    draft_match = DRAFT_RE.search(status_source)
    has_final = bool(re.search(r"\bFINAL\b", status_source))
    has_final_draft = bool(re.search(r"\bFINAL\s+DRAFT\b", status_source))

    if has_final_draft:
        # "FINAL DRAFT" is still a draft until formally released as FINAL.
        meta.version_status = "DRAFT"
        if draft_match and draft_match.group(2):
            meta.draft_number = int(draft_match.group(2))
    elif draft_match:
        meta.version_status = "DRAFT"
        if draft_match.group(2):
            meta.draft_number = int(draft_match.group(2))
    elif has_final:
        meta.version_status = "FINAL"
        meta.draft_number = None
    elif tables and re.search(r"\b(TIMETABLE|EXAMINATION|EXAM|TEACHING)\b", status_source):
        # Only infer DRAFT from fallback headings if primary headings had no status at all.
        fb_draft = DRAFT_RE.search(fallback_upper)
        fb_final_draft = bool(re.search(r"\bFINAL\s+DRAFT\b", fallback_upper))
        fb_final = bool(re.search(r"\bFINAL\b", fallback_upper))
        if fb_final_draft or fb_draft:
            meta.version_status = "DRAFT"
            if fb_draft and fb_draft.group(2):
                meta.draft_number = int(fb_draft.group(2))
        elif fb_final:
            meta.version_status = "FINAL"
        else:
            meta.version_status = "NOT_PUBLISHED"

    return meta


def parse_header_dates_with_outlier_repair(
    raw_headers: list[str],
    academic_year: str | None = None,
) -> tuple[list[dt.date], list[str]]:
    """
    Extract dates from exam table headers and repair outlier years.

    Example real MUST portal bug:
      "Thursday ,10th December 2023" between 9th December 2026 and 11th December 2026
      is repaired to 2026-12-10.
    """
    parsed_items: list[tuple[str, int, int, int]] = []
    for text in raw_headers:
        match = DATE_TOKEN_RE.search(text)
        if not match:
            continue
        day = int(match.group(2))
        month = MONTH_MAP.get(match.group(3).lower().rstrip("."))
        year = int(match.group(4))
        if month is None:
            continue
        parsed_items.append((text, year, month, day))

    if not parsed_items:
        return [], []

    year_counts = Counter(item[1] for item in parsed_items)
    max_freq = max(year_counts.values())
    top_years = sorted(y for y, c in year_counts.items() if c == max_freq)

    dominant_year: int | None = top_years[0]
    if len(top_years) > 1:
        dominant_year = None
        if academic_year:
            m = ACAD_YEAR_RE.search(academic_year)
            if m:
                ay_start, ay_end = int(m.group(1)), int(m.group(2))
                avg_month = sum(item[2] for item in parsed_items) / len(parsed_items)
                preferred = ay_start if avg_month >= 7 else ay_end
                if preferred in top_years:
                    dominant_year = preferred

    repaired_dates: list[dt.date] = []
    repairs: list[str] = []

    for raw_text, year, month, day in parsed_items:
        effective_year = year
        if (
            dominant_year is not None
            and year != dominant_year
            and year_counts[year] <= max(1, len(parsed_items) // 4)
        ):
            # Only repair clear minority outlier years (e.g. 2023 typo inside 2026 headers)
            try:
                dt.date(dominant_year, month, day)
                repairs.append(
                    f"Repaired outlier year in '{raw_text}': {year}-{month:02d}-{day:02d} -> "
                    f"{dominant_year}-{month:02d}-{day:02d}"
                )
                effective_year = dominant_year
            except ValueError:
                pass
        try:
            repaired_dates.append(dt.date(effective_year, month, day))
        except ValueError:
            continue

    unique_sorted = sorted(set(repaired_dates))
    return unique_sorted, repairs


def parse_exam_html(raw_html: str | None) -> ExamParseResult:
    """Parse exam timetable HTML (primary or monitoring team) into date bounds & status."""
    result = ExamParseResult()
    if not raw_html or not raw_html.strip():
        result.warnings.append("Exam HTML body is empty.")
        return result

    cleaned = strip_html_comments(raw_html)
    parser = TolerantTableParser()
    parser.feed(cleaned)
    parser.close()

    result.table_count = len(parser.tables)
    if not parser.tables:
        result.warnings.append("Exam HTML contained zero tables; treating as NOT_PUBLISHED.")
        return result

    meta = parse_page_metadata(
        parser.title,
        parser.headings,
        parser.tables,
        primary_headings=parser.primary_headings,
    )
    result.academic_year = meta.academic_year
    result.semester_number = meta.semester_number
    result.status = meta.version_status
    result.version_label = meta.version_label

    # Scan header rows (and top 2 rows as fallback) of tables to collect date columns
    candidate_headers: list[str] = []
    for table in parser.tables:
        for r_idx, row in enumerate(table.rows[:3]):
            for cell in row:
                if (cell.is_header or r_idx <= 1) and DATE_TOKEN_RE.search(cell.text):
                    candidate_headers.append(cell.text)
        if candidate_headers:
            # All cohort/invigilator tables share the same exam date header row;
            # keep scanning only if first table didn't have headers.
            break

    dates, repairs = parse_header_dates_with_outlier_repair(candidate_headers, meta.academic_year)
    result.repairs.extend(repairs)
    result.date_count = len(dates)

    if not dates:
        result.status = "NOT_PUBLISHED"
        result.warnings.append("No valid examination date headers found.")
        return result

    result.exam_start = dates[0].isoformat()
    result.exam_end = dates[-1].isoformat()

    # Cross-check span sanity (MUST exam windows normally run 1–6 weeks)
    span_days = (dates[-1] - dates[0]).days
    if span_days < 0 or span_days > 60:
        result.warnings.append(
            f"Suspicious exam date span ({result.exam_start} to {result.exam_end}, {span_days} days)."
        )
        result.status = "NOT_PUBLISHED"
        result.exam_start = None
        result.exam_end = None

    return result


# ---------------------------------------------------------------------------
# Teaching timetable parsing
# ---------------------------------------------------------------------------

def _parse_time_24h(hour_str: str, minute_str: str) -> str | None:
    h, m = int(hour_str), int(minute_str)
    if 0 <= h <= 23 and 0 <= m <= 59:
        return f"{h:02d}:{m:02d}"
    return None


def _extract_time_range(text: str) -> tuple[str, str, str] | None:
    m = TIME_RANGE_RE.search(text)
    if not m:
        return None
    start = _parse_time_24h(m.group(1), m.group(2))
    end = _parse_time_24h(m.group(3), m.group(4))
    if not start or not end:
        return None
    slot = f"{start}-{end}"
    return slot, start, end


def _detect_day_label(text: str) -> str | None:
    token = re.sub(r"[^a-z]", "", text.strip().lower())
    return DAY_LOOKUP.get(token)


def _clean_program_label(text: str) -> str:
    return clean_text(text).strip()


CELL_DIVIDER_RE = re.compile(r"^[-–—=]{3,}$")
INLINE_SHARED_LINE_RE = re.compile(
    r"^(shared\s+with\s*:?|with\s*:)\s*(.+?)\s*$",
    re.IGNORECASE,
)
SHARED_TOKEN_SPLIT_RE = re.compile(r"\s*(?:,|;|&|\band\b)\s*", re.IGNORECASE)
PERSON_TITLE_PREFIX_RE = re.compile(r"^(?:dr|prof|mr|mrs|ms|rev|eng)\.?\s+", re.IGNORECASE)
ROOM_HINT_RE = re.compile(
    r"\b("
    r"LT\d*|PLT|MLT|LAB|ROOM|RM|WARDS?(?:-\d+)?|"
    r"MCH(?:\s*\d+|\s*-\s*LR)|IMS(?:G\d{2}|\d{3})|FCI\s*(?:L\d+|LAB\s*\d+)|"
    r"PHARMACY\s+L\d+|IITR\s+PGR|MRRH|MLS\s+OFFICES|RESOURCE\s+CENTER|"
    r"(?:GFL|FFL|SFL|TFL|CFL|OFL|GFS|FFS|SFS|TFS|SG)\d*|"
    r"S\d{3}|E\d{3}|B\d{3}|K\d+|MB\d+|HALL|AUD"
    r")\b",
    re.IGNORECASE,
)


def _strip_balanced_outer_parens(text: str) -> str | None:
    """Strip one pair of outer parentheses only if they wrap the entire string cleanly."""
    stripped = text.strip()
    if not (stripped.startswith("(") and stripped.endswith(")")):
        return stripped
    depth = 0
    for idx, ch in enumerate(stripped):
        if ch == "(":
            depth += 1
        elif ch == ")":
            depth -= 1
            if depth < 0:
                return None
            if depth == 0 and idx != len(stripped) - 1:
                return stripped
    if depth != 0:
        return None
    return stripped[1:-1].strip()


def _extract_inline_cohorts(line: str) -> list[str] | None:
    """Extract explicit inline cohort references such as 'With: BNS III, MBR III'."""
    unwrapped = _strip_balanced_outer_parens(line or "")
    if not unwrapped:
        return None
    # Reject lines with unmatched parentheses (e.g. 'With: BNS III) trailing')
    if unwrapped.count("(") != unwrapped.count(")"):
        return None
    match = INLINE_SHARED_LINE_RE.match(unwrapped)
    if not match:
        return None
    prefix = match.group(1).lower()
    is_explicit_shared = prefix.startswith("shared")
    raw_list = match.group(2).strip()
    if not raw_list:
        return None
    tokens = [clean_text(tok) for tok in SHARED_TOKEN_SPLIT_RE.split(raw_list)]
    cohorts: list[str] = []
    for tok in tokens:
        if not tok or len(tok) > 32 or len(tok.split()) > 4:
            return None
        if PERSON_TITLE_PREFIX_RE.match(tok):
            return None
        # For 'With:', require cohort-like token (at least one uppercase char or digit)
        if not is_explicit_shared and not re.search(r"[A-Z0-9]", tok):
            return None
        cohorts.append(tok)
    return cohorts if cohorts else None


def _split_teaching_cell_blocks(cell_text: str) -> list[list[str]]:
    """
    Split a FET-style teaching cell into one or more logical session blocks.
    Supports explicit <hr> / '---' separators and stacked course-code blocks.
    """
    raw = html.unescape(cell_text or "").strip()
    if not raw:
        return []

    raw_lines = [clean_text(line) for line in re.split(r"[\r\n]+", raw) if clean_text(line)]
    blocks: list[list[str]] = []
    current: list[str] = []
    current_code: str | None = None

    for line in raw_lines:
        if CELL_DIVIDER_RE.match(line):
            if current:
                blocks.append(current)
                current = []
                current_code = None
            continue
        if line in ("-", "—") or line.upper() in ("BREAK", "LUNCH"):
            if current:
                blocks.append(current)
                current = []
                current_code = None
            continue

        # Ignore standalone venue codes like IMS102/IMS103/IMSG01/S403 that happen to match COURSE_CODE_RE
        if ROOM_HINT_RE.fullmatch(line.strip()):
            line_code = None
        else:
            line_code_match = COURSE_CODE_RE.match(line)
            line_code = re.sub(r"\s+", "", line_code_match.group(1)) if line_code_match else None
        if (
            current
            and line_code is not None
            and current_code is not None
            and (
                (line_code != current_code and len(current) >= 2)
                or (line_code == current_code and len(current) >= 3)
            )
        ):
            blocks.append(current)
            current = [line]
            current_code = line_code
            continue

        current.append(line)
        if current_code is None and line_code is not None:
            current_code = line_code

    if current:
        blocks.append(current)
    return blocks


def _extract_header_cohorts(line: str) -> list[str] | None:
    """Detect FET Line-0 attending cohort headers such as 'MBR I, PHA I, BSP I'."""
    raw = clean_text(line)
    if not raw or len(raw) > 160:
        return None
    if COURSE_CODE_RE.search(raw) or ROOM_HINT_RE.fullmatch(raw):
        return None
    if any(pattern.search(raw) for pattern, _ in SPECIAL_SESSION_CODES):
        return None
    if PERSON_TITLE_PREFIX_RE.match(raw):
        return None
    tokens = [clean_text(tok) for tok in raw.split(",") if clean_text(tok)]
    if not tokens:
        return None
    for tok in tokens:
        if len(tok) > 36 or len(tok.split()) > 4:
            return None
        if PERSON_TITLE_PREFIX_RE.match(tok):
            return None
        if not re.search(r"[A-Z]", tok):
            return None
    return tokens


NON_LECTURER_TITLE_WORDS_RE = re.compile(
    r"\b("
    r"introduction|theory|practical|practicals|tutorial|clinical|seminar|lecture|lab|"
    r"health|medicine|surgery|paediatrics|obstetrics|gynaecology|nursing|biology|"
    r"chemistry|physics|mathematics|engineering|programming|management|ethics|"
    r"skills|research|project|anatomy|physiology|pathology|pharmacology|"
    r"biochemistry|microbiology|statistics|economics|law|education|computing|"
    r"systems|design|analysis|science|studies|business|entrepreneurship|communication|"
    r"ward|wards|round|rounds|placement|rotation|clerkship"
    r")\b",
    re.IGNORECASE,
)
LECTURER_NAME_TOKEN_RE = re.compile(
    r"^(?:(?:Dr|Prof|Mr|Mrs|Ms|Rev|Eng)\.?\s+)?[A-Z][a-zA-Z.'-]*(?:\s+[A-Z][a-zA-Z.'-]*){0,3}$"
)


def _looks_like_lecturer_list(line: str) -> bool:
    """Detect single or comma-separated human lecturer names without course/room tokens."""
    raw = clean_text(line)
    if not raw or ROOM_HINT_RE.search(raw) or COURSE_CODE_RE.search(raw):
        return False
    if any(pattern.search(raw) for pattern, _ in SPECIAL_SESSION_CODES):
        return False
    if NON_LECTURER_TITLE_WORDS_RE.search(raw):
        return False
    if re.search(r"\d", raw):
        return False
    parts = [clean_text(part) for part in raw.split(",") if clean_text(part)]
    if not parts:
        return False
    # Require either multiple comma-separated names or an explicit title / 2-4 word person name
    if len(parts) == 1:
        words = parts[0].split()
        if not (PERSON_TITLE_PREFIX_RE.match(parts[0]) or 2 <= len(words) <= 4):
            return False
    return all(LECTURER_NAME_TOKEN_RE.match(part) for part in parts)


def _parse_teaching_block(lines: list[str]) -> dict[str, Any] | None:
    """Parse a single logical teaching session block into entry fields."""
    if not lines:
        return None

    inline_cohorts: list[str] = []
    header_idx = 0
    if len(lines) >= 2:
        line0_has_code = bool(COURSE_CODE_RE.search(lines[0])) or any(
            p.search(lines[0]) for p, _ in SPECIAL_SESSION_CODES
        )
        line1_has_code = bool(COURSE_CODE_RE.search(lines[1])) or any(
            p.search(lines[1]) for p, _ in SPECIAL_SESSION_CODES
        )
        if not line0_has_code and line1_has_code:
            header_cohorts = _extract_header_cohorts(lines[0])
            if header_cohorts:
                inline_cohorts.extend(header_cohorts)
                header_idx = 1

    work_lines = lines[header_idx:]
    joined = " | ".join(work_lines)
    code_match = COURSE_CODE_RE.search(work_lines[0]) or COURSE_CODE_RE.search(joined)
    active_code_re: re.Pattern[str] = COURSE_CODE_RE
    is_special_block = False
    if code_match:
        course_code = re.sub(r"\s+", "", code_match.group(1))
    else:
        special_code: str | None = None
        for pattern, canonical in SPECIAL_SESSION_CODES:
            if pattern.search(joined):
                special_code = canonical
                active_code_re = pattern
                is_special_block = True
                break
        if special_code is None:
            return None
        course_code = special_code

    session_type: str | None = None
    for st in ("PRACTICAL", "TUTORIAL", "CLINICAL", "THEORY", "SEMINAR", "LECTURE", "LAB"):
        if re.search(rf"\b{st}\b", joined, re.IGNORECASE):
            session_type = st
            break

    is_combined_code = "/" in course_code
    has_ward_context = bool(re.search(r"\bwards?\b", joined, re.IGNORECASE))

    # Heuristic line extraction: code/title first, room/lecturer/inline cohorts in remaining lines
    consumed_second_line = False
    course_title = work_lines[0]
    if active_code_re.search(course_title) or course_code in course_title.replace(" ", ""):
        remainder = active_code_re.sub("", course_title, count=1).strip(" -:|,")
        if remainder:
            course_title = remainder
        elif (
            len(work_lines) > 1
            and _extract_inline_cohorts(work_lines[1]) is None
            and not ROOM_HINT_RE.search(work_lines[1])
            and not (is_combined_code and _looks_like_lecturer_list(work_lines[1]))
        ):
            course_title = work_lines[1]
            consumed_second_line = True
        elif is_combined_code:
            course_title = "Clinical Ward Round" if has_ward_context else "Combined Session"
        else:
            course_title = work_lines[0] if is_special_block else course_code
    course_title = re.sub(
        r"\s*(?:\(\s*(?:THEORY|PRACTICAL|TUTORIAL|CLINICAL|SEMINAR|LECTURE|LAB)\s*\)|[-–:]\s*(?:THEORY|PRACTICAL|TUTORIAL|CLINICAL|SEMINAR|LECTURE|LAB))\s*$",
        "",
        course_title,
        flags=re.IGNORECASE,
    )
    course_title = re.sub(
        r"\s+(?:THEORY|PRACTICAL|TUTORIAL|CLINICAL|SEMINAR|LECTURE|LAB)\s*$",
        "",
        course_title,
    ).strip(" -:|,") or (
        ("Clinical Ward Round" if has_ward_context else "Combined Session")
        if is_combined_code
        else course_code
    )

    lecturer: str | None = None
    room: str | None = None
    detail_start_idx = 2 if consumed_second_line else 1
    for line in work_lines[detail_start_idx:]:
        if not line:
            continue
        parsed_inline = _extract_inline_cohorts(line)
        if parsed_inline is not None:
            inline_cohorts.extend(parsed_inline)
            continue
        if session_type and line.upper() == session_type:
            continue
        if line.replace(" ", "") == course_code:
            continue
        if room is None and ROOM_HINT_RE.search(line):
            room = line
        elif lecturer is None and _looks_like_lecturer_list(line):
            lecturer = line
        elif lecturer is None and not re.search(r"^\d+$", line) and len(line.split()) <= 6:
            lecturer = line
        elif room is None:
            room = line

    return {
        "course_code": course_code,
        "course_title": course_title,
        "session_type": session_type,
        "lecturer": lecturer,
        "room": room,
        "_inline_cohorts": inline_cohorts,
    }


def _parse_teaching_cell_entries(cell_text: str) -> list[dict[str, Any]]:
    """Parse all valid teaching sessions stacked inside a single HTML cell."""
    parsed_entries: list[dict[str, Any]] = []
    for block in _split_teaching_cell_blocks(cell_text):
        parsed = _parse_teaching_block(block)
        if parsed is not None:
            parsed_entries.append(parsed)
    return parsed_entries


def _parse_teaching_cell(cell_text: str) -> dict[str, Any] | None:
    """Parse the first teaching session in a cell (kept for single-entry callers)."""
    entries = _parse_teaching_cell_entries(cell_text)
    if not entries:
        return None
    first = dict(entries[0])
    first.pop("_inline_cohorts", None)
    return first


def aggregate_shared_cohorts(entries: list[dict[str, Any]]) -> list[dict[str, Any]]:
    """
    Populate `shared_with` across cohorts sharing the exact same session slot
    `(day, start_time, end_time, course_code, room)` plus any inline cell cohort hints.
    """
    slot_groups: dict[tuple[str, str, str, str, str], set[str]] = {}
    for entry in entries:
        room_norm = (entry.get("room") or "").strip().upper()
        slot_key = (
            entry["day"],
            entry["start_time"],
            entry.get("end_time") or "",
            entry["course_code"].upper(),
            room_norm,
        )
        slot_groups.setdefault(slot_key, set()).add(entry["program_group"])

    result: list[dict[str, Any]] = []
    for entry in entries:
        cleaned = dict(entry)
        inline_cohorts = cleaned.pop("_inline_cohorts", []) or []
        own_group = cleaned["program_group"]
        own_lower = own_group.lower()

        room_norm = (cleaned.get("room") or "").strip().upper()
        slot_key = (
            cleaned["day"],
            cleaned["start_time"],
            cleaned.get("end_time") or "",
            cleaned["course_code"].upper(),
            room_norm,
        )
        cohorts_by_lower: dict[str, str] = {}
        for cohort in list(cleaned.get("shared_with") or []) + list(slot_groups.get(slot_key, set())) + list(inline_cohorts):
            label = clean_text(cohort)
            if not label:
                continue
            low = label.lower()
            if low == own_lower:
                continue
            cohorts_by_lower.setdefault(low, label)

        cleaned["shared_with"] = sorted(cohorts_by_lower.values())
        result.append(cleaned)
    return result


_BENIGN_EMPTY_CELL_RE = re.compile(
    r"^(?:[-–—_./\\*]+|n/?a|tbd|tba|nil|none|free|break|lunch|tea|vacant|no\s+class(?:es)?|reserved|chapel|assembly|sports?)$",
    re.IGNORECASE,
)


def _is_benign_empty_cell(text: str) -> bool:
    cleaned = clean_text(text)
    if not cleaned:
        return True
    return bool(_BENIGN_EMPTY_CELL_RE.match(cleaned))


def _ingest_teaching_cell(
    cell_obj: HtmlCell,
    day: str,
    slot: str,
    start_time: str,
    end_time: str,
    program_group: str,
    nk_group: str,
    dedup: dict[str, dict[str, Any]],
    seen_cells: dict[int, list[dict[str, Any]]],
    telemetry: TeachingParseResult | None = None,
) -> None:
    cell_id = id(cell_obj)
    if cell_id in seen_cells:
        for existing in seen_cells[cell_id]:
            if existing["day"] == day and end_time > existing["end_time"]:
                existing["end_time"] = end_time
        return

    raw_cleaned = clean_text(cell_obj.text)
    is_meaningful = bool(raw_cleaned) and not _is_benign_empty_cell(raw_cleaned)
    if is_meaningful and telemetry is not None:
        telemetry.non_empty_cells += 1

    if is_meaningful and end_time <= start_time and telemetry is not None:
        telemetry.invalid_time_ranges += 1

    parsed_entries = _parse_teaching_cell_entries(cell_obj.text)
    if not parsed_entries:
        if is_meaningful and telemetry is not None:
            telemetry.unparsed_cells += 1
            if len(telemetry.unparsed_samples) < 10:
                snippet = raw_cleaned[:80]
                telemetry.unparsed_samples.append(f"{program_group} [{day} {slot}]: {snippet}")
        seen_cells[cell_id] = []
        return

    registered: list[dict[str, Any]] = []
    for parsed_cell in parsed_entries:
        base_nk = f"{nk_group}|{sanitize_natural_key_part(parsed_cell['course_code'])}|{day}|{start_time}"
        entry = {
            "natural_key": base_nk,
            "program_group": program_group,
            "day": day,
            "time_slot": slot,
            "start_time": start_time,
            "end_time": end_time,
            "course_code": parsed_cell["course_code"],
            "course_title": parsed_cell["course_title"],
            "session_type": parsed_cell["session_type"],
            "lecturer": parsed_cell["lecturer"],
            "room": parsed_cell["room"],
            "shared_with": [],
            "_inline_cohorts": parsed_cell.get("_inline_cohorts", []),
        }
        nk = base_nk
        if nk in dedup:
            existing = dedup[nk]
            same_payload = (
                existing["course_title"] == entry["course_title"]
                and existing["session_type"] == entry["session_type"]
                and existing["lecturer"] == entry["lecturer"]
                and existing["room"] == entry["room"]
            )
            if same_payload:
                existing_inline = existing.get("_inline_cohorts", []) or []
                for hint in entry["_inline_cohorts"]:
                    if hint not in existing_inline:
                        existing_inline.append(hint)
                existing["_inline_cohorts"] = existing_inline
                if existing not in registered:
                    registered.append(existing)
                continue
            room_suffix = sanitize_natural_key_part(entry["room"] or "")
            candidate = f"{base_nk}__{room_suffix}" if room_suffix else ""
            if candidate and candidate not in dedup:
                nk = candidate
            else:
                seq = 2
                while f"{base_nk}__{seq}" in dedup:
                    seq += 1
                nk = f"{base_nk}__{seq}"
            entry["natural_key"] = nk
        dedup[nk] = entry
        registered.append(entry)
    seen_cells[cell_id] = registered


def parse_teaching_html(raw_html: str | None) -> TeachingParseResult:
    """Parse teaching timetable HTML into schema-aligned TimetableEntry dicts."""
    result = TeachingParseResult()
    if not raw_html or not raw_html.strip():
        result.warnings.append("Teaching HTML body is empty.")
        return result

    cleaned = strip_html_comments(raw_html)
    parser = TolerantTableParser()
    parser.feed(cleaned)
    parser.close()

    result.table_count = len(parser.tables)
    if not parser.tables:
        result.warnings.append("Teaching HTML contained zero tables.")
        return result

    meta = parse_page_metadata(
        parser.title,
        parser.headings,
        parser.tables,
        primary_headings=parser.primary_headings,
    )
    result.academic_year = meta.academic_year
    result.semester_number = meta.semester_number
    result.status = meta.version_status
    result.draft_number = meta.draft_number
    result.version_label = meta.version_label

    dedup: dict[str, dict[str, Any]] = {}

    for table in parser.tables:
        grid = expand_table_grid(table.rows)
        if len(grid) < 2:
            continue

        program_group = _clean_program_label(table.caption or table.heading_before)
        header_row_idx = 0

        # Detect if row 0 is a cohort title banner (single unique value across colspan)
        unique_row0 = sorted({clean_text(c.text) for c in grid[0] if clean_text(c.text)})
        if (
            len(unique_row0) == 1
            and _detect_day_label(unique_row0[0]) is None
            and _extract_time_range(unique_row0[0]) is None
        ):
            caption_is_generic = (
                not program_group
                or "TIMETABLE" in program_group.upper()
                or "SEMESTER" in program_group.upper()
                or bool(ACAD_YEAR_RE.search(program_group))
            )
            if caption_is_generic:
                program_group = _clean_program_label(unique_row0[0])
            header_row_idx = 1
        if not program_group or header_row_idx >= len(grid):
            continue

        nk_group = sanitize_natural_key_part(program_group)
        headers = grid[header_row_idx]
        day_cols: dict[int, str] = {}
        time_cols: dict[int, tuple[str, str, str]] = {}
        for c_idx, cell in enumerate(headers):
            d = _detect_day_label(cell.text)
            if d:
                day_cols[c_idx] = d
            t = _extract_time_range(cell.text)
            if t:
                time_cols[c_idx] = t

        # Mode A: columns are days, column 0 holds time slots (merge rowspan blocks sharing same HtmlCell)
        if day_cols:
            seen_cells: dict[int, list[dict[str, Any]]] = {}
            for r_idx in range(header_row_idx + 1, len(grid)):
                row = grid[r_idx]
                if not row:
                    continue
                time_info = _extract_time_range(row[0].text)
                if not time_info:
                    continue
                slot, start_time, end_time = time_info
                for c_idx, day in day_cols.items():
                    if c_idx >= len(row):
                        continue
                    _ingest_teaching_cell(
                        row[c_idx], day, slot, start_time, end_time,
                        program_group, nk_group, dedup, seen_cells,
                        telemetry=result,
                    )
        # Mode B: columns are time slots, column 0 holds day names (merge colspan blocks sharing same HtmlCell)
        elif time_cols:
            seen_cells = {}
            for r_idx in range(header_row_idx + 1, len(grid)):
                row = grid[r_idx]
                if not row:
                    continue
                day = _detect_day_label(row[0].text)
                if not day:
                    continue
                for c_idx, (slot, start_time, end_time) in time_cols.items():
                    if c_idx >= len(row):
                        continue
                    _ingest_teaching_cell(
                        row[c_idx], day, slot, start_time, end_time,
                        program_group, nk_group, dedup, seen_cells,
                        telemetry=result,
                    )

    aggregated = aggregate_shared_cohorts(list(dedup.values()))
    result.entries = sorted(
        aggregated,
        key=lambda e: (e["program_group"], e["course_code"], e["day"], e["start_time"]),
    )
    if not result.entries:
        result.warnings.append("Teaching HTML parsed 0 valid lecture entries.")
    return result


# ---------------------------------------------------------------------------
# Calendar & metadata merge + validation (anti-downgrade & idempotency)
# ---------------------------------------------------------------------------

def format_date_display(start_iso: str, end_iso: str) -> str:
    s = dt.date.fromisoformat(start_iso)
    e = dt.date.fromisoformat(end_iso)
    s_month = py_calendar.month_abbr[s.month]
    e_month = py_calendar.month_abbr[e.month]
    if s == e:
        return f"{s_month} {s.day}, {s.year}"
    if s.year == e.year:
        return f"{s_month} {s.day} – {e_month} {e.day}, {e.year}"
    return f"{s_month} {s.day}, {s.year} – {e_month} {e.day}, {e.year}"


def compute_easter_sunday(year: int) -> dt.date:
    """Compute Gregorian Easter Sunday using the Anonymous Gregorian (Meeus/Jones/Butcher) algorithm."""
    a = year % 19
    b = year // 100
    c = year % 100
    d = b // 4
    e = b % 4
    f = (b + 8) // 25
    g = (b - f + 1) // 3
    h = (19 * a + b - d - g + 15) % 30
    i = c // 4
    k = c % 4
    l_val = (32 + 2 * e + 2 * i - h - k) % 7
    m = (a + 11 * h + 22 * l_val) // 451
    month = (h + l_val - 7 * m + 114) // 31
    day = ((h + l_val - 7 * m + 114) % 31) + 1
    return dt.date(year, month, day)


def build_uganda_public_holidays_for_year(year: int) -> list[dict[str, Any]]:
    """Build statutory Uganda public holidays (plus Easter & known provisional lunar dates) for a year."""
    fixed: list[tuple[str, str, int, int]] = [
        ("new_years_day", "New Year's Day (Public Holiday)", 1, 1),
        ("nrm_liberation_day", "NRM Liberation Day (Public Holiday)", 1, 26),
        ("janani_luwum_day", "Archbishop Janani Luwum Day (Public Holiday)", 2, 16),
        ("womens_day", "International Women's Day (Public Holiday)", 3, 8),
        ("labour_day", "Labour Day (Public Holiday)", 5, 1),
        ("martyrs_day", "Uganda Martyrs' Day (Public Holiday)", 6, 3),
        ("heroes_day", "National Heroes' Day (Public Holiday)", 6, 9),
        ("independence_day", "Independence Day (Public Holiday)", 10, 9),
        ("christmas_day", "Christmas Day (Public Holiday)", 12, 25),
        ("boxing_day", "Boxing Day (Public Holiday)", 12, 26),
    ]
    holidays: list[dict[str, Any]] = []
    for base_id, title, month, day in fixed:
        iso = dt.date(year, month, day).isoformat()
        holidays.append({
            "id": base_id,
            "title": title,
            "description": "National Public Holiday. University lectures and administrative offices closed.",
            "date_display": format_date_display(iso, iso),
            "start_date": iso,
            "end_date": iso,
            "phase": "RECESS",
            "category": "HOLIDAY",
            "status": "CONFIRMED",
            "source_ref": "Uganda Public Holidays Act",
            "is_holiday": True,
        })

    easter_sun = compute_easter_sunday(year)
    good_fri = (easter_sun - dt.timedelta(days=2)).isoformat()
    easter_mon = (easter_sun + dt.timedelta(days=1)).isoformat()
    holidays.append({
        "id": "easter_break",
        "title": "Easter Recess (Public Holiday)",
        "description": "Good Friday through Easter Monday national public holidays.",
        "date_display": format_date_display(good_fri, easter_mon),
        "start_date": good_fri,
        "end_date": easter_mon,
        "phase": "RECESS",
        "category": "HOLIDAY",
        "status": "CONFIRMED",
        "source_ref": "Uganda Public Holidays Act",
        "is_holiday": True,
    })

    for hol_id, title, iso, desc in PROVISIONAL_UGANDA_LUNAR_HOLIDAYS:
        if iso.startswith(f"{year}-"):
            holidays.append({
                "id": hol_id,
                "title": title,
                "description": desc,
                "date_display": format_date_display(iso, iso),
                "start_date": iso,
                "end_date": iso,
                "phase": "RECESS",
                "category": "HOLIDAY",
                "status": "PROVISIONAL",
                "source_ref": "Uganda Public Holidays (Lunar Estimate)",
                "is_holiday": True,
            })
    return holidays


def merge_uganda_holidays_into_calendar(
    existing_calendar: dict[str, Any],
    now_ms: int | None = None,
) -> tuple[dict[str, Any], bool, list[str]]:
    """
    Insert missing Uganda public holidays that overlap any semester window [start_date, end_date].
    Existing milestones matching by id or overlapping holiday date are never overwritten.
    """
    updated = json.loads(json.dumps(existing_calendar))
    sem_ranges: list[tuple[dt.date, dt.date]] = []
    years: set[int] = set()
    for sem in updated.get("semesters", []):
        try:
            sd = dt.date.fromisoformat(sem["start_date"])
            ed = dt.date.fromisoformat(sem["end_date"])
            if ed >= sd:
                sem_ranges.append((sd, ed))
                years.update(range(sd.year, ed.year + 1))
        except Exception:
            continue
    if not sem_ranges:
        return updated, False, []

    milestones: list[dict[str, Any]] = list(updated.get("milestones", []))
    existing_ids = {str(m.get("id", "")) for m in milestones}
    existing_holiday_ranges: list[tuple[dt.date, dt.date]] = []
    for m in milestones:
        if m.get("is_holiday") or str(m.get("category", "")).upper() == "HOLIDAY":
            try:
                existing_holiday_ranges.append((
                    dt.date.fromisoformat(m["start_date"]),
                    dt.date.fromisoformat(m.get("end_date") or m["start_date"]),
                ))
            except Exception:
                continue

    added: list[str] = []
    for yr in sorted(years):
        for hol in build_uganda_public_holidays_for_year(yr):
            hs = dt.date.fromisoformat(hol["start_date"])
            he = dt.date.fromisoformat(hol["end_date"])
            in_semester = any(hs <= sed and he >= ssd for ssd, sed in sem_ranges)
            if not in_semester:
                continue
            if hol["id"] in existing_ids:
                continue
            overlaps_existing_hol = any(hs <= eed and he >= esd for esd, eed in existing_holiday_ranges)
            if overlaps_existing_hol:
                continue
            milestones.append(hol)
            existing_ids.add(hol["id"])
            existing_holiday_ranges.append((hs, he))
            added.append(f"{hol['title']} ({hol['date_display']})")

    if not added:
        return updated, False, []

    milestones.sort(key=lambda m: (str(m.get("start_date", "")), str(m.get("end_date", "")), str(m.get("id", ""))))
    updated["milestones"] = milestones
    updated["last_updated"] = int(now_ms if now_ms is not None else time.time() * 1000)
    notes = [f"Auto-synced Uganda public holiday(s): {', '.join(added)}."]
    return updated, True, notes


def validate_calendar_schema(cal: dict[str, Any]) -> list[str]:
    """Validate academic_calendar.json against AcademicCalendarEngine.parseConfigJson rules."""
    errors: list[str] = []
    if not isinstance(cal.get("academic_year"), str) or not cal["academic_year"].strip():
        errors.append("Missing or empty academic_year")
    semesters = cal.get("semesters")
    if not isinstance(semesters, list) or not semesters:
        errors.append("semesters must be a non-empty list")
        return errors

    sem_by_num: dict[int, dict[str, Any]] = {}
    for i, sem in enumerate(semesters):
        try:
            start = dt.date.fromisoformat(sem["start_date"])
            end = dt.date.fromisoformat(sem["end_date"])
            if end < start:
                errors.append(f"semester[{i}] end_date precedes start_date")
        except Exception as exc:
            errors.append(f"semester[{i}] invalid start_date/end_date: {exc}")
            continue

        t_raw = sem.get("teaching_start_date")
        if t_raw:
            try:
                t_start = dt.date.fromisoformat(str(t_raw))
                if not (start <= t_start <= end):
                    errors.append(f"semester[{i}] teaching_start_date outside [start_date, end_date]")
            except Exception as exc:
                errors.append(f"semester[{i}] invalid teaching_start_date: {exc}")

        status = str(sem.get("exam_status", "NOT_PUBLISHED")).upper()
        if status not in ALLOWED_EXAM_STATUSES:
            errors.append(f"semester[{i}] invalid exam_status '{status}'")

        es = sem.get("exam_start_date")
        ee = sem.get("exam_end_date")
        if es or ee:
            try:
                es_d = dt.date.fromisoformat(str(es))
                ee_d = dt.date.fromisoformat(str(ee))
                if ee_d < es_d:
                    errors.append(f"semester[{i}] exam_end_date precedes exam_start_date")
            except Exception as exc:
                errors.append(f"semester[{i}] invalid exam dates: {exc}")

        sem_num = sem.get("number")
        if isinstance(sem_num, int):
            sem_by_num[sem_num] = sem

    seen_ids: set[str] = set()
    milestone_by_id: dict[str, dict[str, Any]] = {}
    for i, m in enumerate(cal.get("milestones", [])):
        mid = str(m.get("id", "")).strip()
        if not mid:
            errors.append(f"milestone[{i}] missing or empty id")
        elif mid in seen_ids:
            errors.append(f"milestone[{i}] duplicate id '{mid}'")
        else:
            seen_ids.add(mid)
            milestone_by_id[mid] = m

        phase = str(m.get("phase", "")).upper()
        if phase not in ALLOWED_PHASES:
            errors.append(f"milestone[{i}] invalid phase '{phase}'")
        category = m.get("category")
        if category is not None and str(category).upper() not in ALLOWED_MILESTONE_CATEGORIES:
            errors.append(f"milestone[{i}] invalid category '{category}'")
        m_status = m.get("status")
        if m_status is not None and str(m_status).upper() not in ALLOWED_MILESTONE_STATUSES:
            errors.append(f"milestone[{i}] invalid status '{m_status}'")
        try:
            s = dt.date.fromisoformat(m["start_date"])
            e = dt.date.fromisoformat(m.get("end_date") or m["start_date"])
            if e < s:
                errors.append(f"milestone[{i}] end_date precedes start_date")
        except Exception as exc:
            errors.append(f"milestone[{i}] invalid dates: {exc}")

    for sem_num, sem in sem_by_num.items():
        if str(sem.get("exam_status", "")).upper() == "FINAL":
            ms = milestone_by_id.get(f"sem{sem_num}_exams")
            if ms and sem.get("exam_start_date") and sem.get("exam_end_date"):
                if ms.get("start_date") != sem.get("exam_start_date") or ms.get("end_date") != sem.get("exam_end_date"):
                    errors.append(f"sem{sem_num}_exams milestone does not match FINAL semester exam bounds")

    return errors


def merge_exam_into_calendar(
    existing_calendar: dict[str, Any],
    exam_result: ExamParseResult,
    monitoring_result: ExamParseResult | None = None,
    now_ms: int | None = None,
) -> tuple[dict[str, Any], bool, list[str]]:
    """
    Merge parsed exam status/bounds into academic_calendar.json safely.
    Returns (merged_calendar, changed, notes).
    """
    notes: list[str] = []
    updated = json.loads(json.dumps(existing_calendar))

    if monitoring_result and monitoring_result.exam_start and exam_result.exam_start:
        if (
            monitoring_result.exam_start != exam_result.exam_start
            or monitoring_result.exam_end != exam_result.exam_end
        ):
            notes.append(
                "Cross-check warning: monitoring team exam bounds "
                f"({monitoring_result.exam_start}..{monitoring_result.exam_end}) differ from "
                f"primary exam timetable ({exam_result.exam_start}..{exam_result.exam_end})."
            )

    if exam_result.status == "NOT_PUBLISHED" or not exam_result.exam_start or not exam_result.exam_end:
        notes.append("Exam timetable is NOT_PUBLISHED or unavailable; existing calendar preserved.")
        return updated, False, notes

    if exam_result.academic_year and exam_result.academic_year != updated.get("academic_year"):
        notes.append(
            f"Portal exam academic year ({exam_result.academic_year}) differs from active calendar "
            f"({updated.get('academic_year')}); skipping automatic merge."
        )
        return updated, False, notes

    if exam_result.semester_number not in (1, 2):
        notes.append("Could not determine semester number from exam page heading; skipping merge.")
        return updated, False, notes

    target_sem = next(
        (s for s in updated.get("semesters", []) if s.get("number") == exam_result.semester_number),
        None,
    )
    if target_sem is None:
        notes.append(f"Semester {exam_result.semester_number} not found in academic_calendar.json; skipping merge.")
        return updated, False, notes

    current_status = str(target_sem.get("exam_status", "NOT_PUBLISHED")).upper()
    incoming_status = exam_result.status.upper()

    # Anti-downgrade rule: FINAL is never overwritten by DRAFT or NOT_PUBLISHED.
    if current_status == "FINAL" and incoming_status != "FINAL":
        notes.append(
            f"Preserved FINAL exams for Semester {exam_result.semester_number}; "
            f"blocked incoming {incoming_status} payload."
        )
        return updated, False, notes

    clean_label = smart_title_case(exam_result.version_label)
    changed = False

    if incoming_status == "FINAL":
        desired_fields = {
            "exam_start_date": exam_result.exam_start,
            "exam_end_date": exam_result.exam_end,
            "exam_status": "FINAL",
            "exam_version_label": clean_label or target_sem.get("exam_version_label", ""),
        }
        for key, value in desired_fields.items():
            if value and target_sem.get(key) != value:
                target_sem[key] = value
                changed = True

        # Update matching sem{N}_exams milestone only on FINAL exam schedule
        milestone_id = f"sem{exam_result.semester_number}_exams"
        desired_display = format_date_display(exam_result.exam_start, exam_result.exam_end)
        for ms in updated.get("milestones", []):
            if ms.get("id") == milestone_id:
                desired_ms = {
                    "start_date": exam_result.exam_start,
                    "end_date": exam_result.exam_end,
                    "date_display": desired_display,
                    "category": "ASSESSMENT",
                    "status": "CONFIRMED",
                    "source_ref": "timetable.must.ac.ug",
                }
                for mk, mv in desired_ms.items():
                    if ms.get(mk) != mv:
                        ms[mk] = mv
                        changed = True
                break
        if target_sem.get("end_date") and exam_result.exam_end > str(target_sem["end_date"]):
            notes.append(
                f"Cross-check warning: Semester {exam_result.semester_number} FINAL exam end "
                f"({exam_result.exam_end}) extends past semester end_date ({target_sem['end_date']})."
            )
        if changed:
            notes.append(
                f"Updated Semester {exam_result.semester_number} FINAL exams to "
                f"{exam_result.exam_start} – {exam_result.exam_end}."
            )
    elif incoming_status == "DRAFT" and current_status != "FINAL":
        # Record DRAFT status cleanly without touching official exam milestone bounds
        if target_sem.get("exam_status") != "DRAFT":
            target_sem["exam_status"] = "DRAFT"
            changed = True
        if clean_label and target_sem.get("exam_version_label") != clean_label:
            target_sem["exam_version_label"] = clean_label
            changed = True
        if changed:
            notes.append(
                f"Recorded Semester {exam_result.semester_number} DRAFT exam schedule "
                f"({exam_result.exam_start} – {exam_result.exam_end}); awaiting FINAL before updating milestone."
            )

    if changed:
        updated["last_updated"] = int(now_ms if now_ms is not None else time.time() * 1000)

    return updated, changed, notes


def compute_entries_hash(entries: list[dict[str, Any]]) -> str:
    """Compute canonical order-independent SHA-256 hash over timetable entries."""
    canonical = sorted(
        entries,
        key=lambda e: (
            str(e.get("natural_key", "")),
            str(e.get("program_group", "")),
            str(e.get("day", "")),
            str(e.get("start_time", "")),
        ),
    )
    payload = json.dumps(canonical, sort_keys=True, separators=(",", ":"), ensure_ascii=False)
    digest = hashlib.sha256(payload.encode("utf-8")).hexdigest()
    return f"sha256:{digest}"


def serialize_json_payload(data: Any) -> str:
    return json.dumps(data, indent=2, ensure_ascii=False) + "\n"


def compute_bundle_sha256(entries: list[dict[str, Any]]) -> str:
    """Compute SHA-256 over the exact UTF-8 bytes written to timetable_export.json."""
    digest = hashlib.sha256(serialize_json_payload(entries).encode("utf-8")).hexdigest()
    return f"sha256:{digest}"


def build_release_id(metadata: dict[str, Any], content_hash: str) -> str:
    year = str(metadata.get("academic_year") or "unknown").replace("/", "-")
    sem = str(metadata.get("semester") or "sem").lower().replace(" ", "")
    if metadata.get("is_final"):
        ver = "final"
    else:
        dn = metadata.get("draft_number") or 1
        ver = f"draft{dn}"
    short_hash = content_hash.removeprefix("sha256:")[:10]
    return f"{year}_{sem}_{ver}_{short_hash}"


def compute_teaching_diff(
    existing_entries: list[dict[str, Any]],
    incoming_entries: list[dict[str, Any]],
    sample_limit: int = 10,
) -> dict[str, Any]:
    """Compute structured session- and cohort-level diff between two timetable snapshots."""
    existing_by_key = {str(e["natural_key"]): e for e in existing_entries if e.get("natural_key")}
    incoming_by_key = {str(e["natural_key"]): e for e in incoming_entries if e.get("natural_key")}

    existing_keys = set(existing_by_key)
    incoming_keys = set(incoming_by_key)
    added_keys = sorted(incoming_keys - existing_keys)
    removed_keys = sorted(existing_keys - incoming_keys)
    common_keys = sorted(existing_keys & incoming_keys)

    changed_keys: list[str] = []
    field_changes = Counter()
    samples: list[str] = []

    def _fmt_entry(e: dict[str, Any]) -> str:
        return f"{e.get('program_group', '?')} {e.get('course_code', '?')} {e.get('day', '?')} {e.get('start_time', '?')}-{e.get('end_time', '?')} @ {e.get('room') or 'TBD'}"

    for k in common_keys:
        old = existing_by_key[k]
        new = incoming_by_key[k]
        if old == new:
            continue
        changed_keys.append(k)
        diffs: list[str] = []
        for fld in ("start_time", "end_time", "day", "room", "lecturer", "course_title", "session_type", "shared_with"):
            if old.get(fld) != new.get(fld):
                field_changes[fld] += 1
                if fld in ("start_time", "end_time", "day", "room"):
                    diffs.append(f"{fld}: {old.get(fld)} → {new.get(fld)}")
        if len(samples) < sample_limit:
            detail = ", ".join(diffs) if diffs else "metadata updated"
            samples.append(f"~ {new.get('program_group', '?')} {new.get('course_code', '?')}: {detail}")

    for k in added_keys:
        if len(samples) >= sample_limit:
            break
        samples.append(f"+ {_fmt_entry(incoming_by_key[k])}")

    for k in removed_keys:
        if len(samples) >= sample_limit:
            break
        samples.append(f"- {_fmt_entry(existing_by_key[k])}")

    existing_cohorts = Counter(str(e.get("program_group", "")) for e in existing_entries if e.get("program_group"))
    incoming_cohorts = Counter(str(e.get("program_group", "")) for e in incoming_entries if e.get("program_group"))
    cohorts_added = sorted(set(incoming_cohorts) - set(existing_cohorts))
    cohorts_removed = sorted(set(existing_cohorts) - set(incoming_cohorts))

    cohort_drops: list[dict[str, Any]] = []
    for cohort in sorted(set(existing_cohorts) & set(incoming_cohorts)):
        old_n = existing_cohorts[cohort]
        new_n = incoming_cohorts[cohort]
        lost = old_n - new_n
        if old_n > 0 and lost >= 2 and (lost / old_n) > 0.20:
            cohort_drops.append({
                "cohort": cohort,
                "before": old_n,
                "after": new_n,
                "drop_ratio": round(lost / old_n, 4),
            })

    total_changed = len(added_keys) + len(removed_keys) + len(changed_keys)
    denom = max(1, len(existing_entries))
    return {
        "existing_total": len(existing_entries),
        "incoming_total": len(incoming_entries),
        "added_count": len(added_keys),
        "removed_count": len(removed_keys),
        "changed_count": len(changed_keys),
        "total_changed": total_changed,
        "change_ratio": round(total_changed / denom, 4) if existing_entries else 1.0,
        "field_changes": dict(field_changes),
        "cohorts_added": cohorts_added,
        "cohorts_removed": cohorts_removed,
        "cohort_drops": cohort_drops,
        "sample_changes": samples,
    }


def evaluate_teaching_update(
    existing_metadata: dict[str, Any],
    existing_entries: list[dict[str, Any]],
    teaching_result: TeachingParseResult,
    allow_shrink: bool = False,
    now_ms: int | None = None,
) -> tuple[dict[str, Any], list[dict[str, Any]], bool, list[str]]:
    """
    Decide whether to promote a newly scraped teaching timetable.
    Returns (metadata, entries, changed, notes).
    """
    notes: list[str] = []
    if teaching_result.status == "NOT_PUBLISHED" or not teaching_result.entries:
        notes.append("Teaching timetable unavailable or parsed 0 entries; existing files preserved.")
        return existing_metadata, existing_entries, False, notes

    existing_is_final = bool(existing_metadata.get("is_final", False))
    existing_year = existing_metadata.get("academic_year")
    existing_sem = existing_metadata.get("semester")
    existing_draft = existing_metadata.get("draft_number")
    incoming_sem_label = (
        f"Semester {teaching_result.semester_number}"
        if teaching_result.semester_number in (1, 2)
        else existing_sem or "Semester 1"
    )
    same_term = (
        (not teaching_result.academic_year or teaching_result.academic_year == existing_year)
        and incoming_sem_label == existing_sem
    )

    if same_term and existing_is_final and teaching_result.status != "FINAL":
        notes.append(
            f"Preserved FINAL teaching timetable for {existing_year} {existing_sem}; "
            f"blocked incoming {teaching_result.status} scrape."
        )
        return existing_metadata, existing_entries, False, notes

    if (
        same_term
        and not existing_is_final
        and teaching_result.status == "DRAFT"
        and isinstance(existing_draft, int)
        and isinstance(teaching_result.draft_number, int)
        and teaching_result.draft_number < existing_draft
    ):
        notes.append(
            f"Blocked draft regression for {existing_year} {existing_sem}: "
            f"Draft {existing_draft} -> Draft {teaching_result.draft_number}."
        )
        return existing_metadata, existing_entries, False, notes

    min_expected = max(100, int(len(existing_entries) * 0.5)) if existing_entries else 1
    if not allow_shrink and len(teaching_result.entries) < min_expected:
        notes.append(
            f"Rejected collapsed teaching scrape ({len(teaching_result.entries)} entries < "
            f"minimum {min_expected}); existing timetable preserved."
        )
        return existing_metadata, existing_entries, False, notes

    is_final = teaching_result.status == "FINAL"
    if is_final:
        version_label = "Final Timetable"
        status_label = "Official Final"
        draft_number = None
    else:
        draft_number = teaching_result.draft_number or (existing_draft if same_term and isinstance(existing_draft, int) else 1)
        version_label = f"Draft {draft_number}"
        status_label = "Draft"

    content_hash = compute_entries_hash(teaching_result.entries)
    bundle_sha256 = compute_bundle_sha256(teaching_result.entries)
    new_meta = {
        "schema_version": 1,
        "version_label": version_label,
        "status": status_label,
        "is_final": is_final,
        "draft_number": draft_number,
        "academic_year": teaching_result.academic_year or existing_year or "2026/2027",
        "semester": incoming_sem_label,
        "release_notes": teaching_result.version_label or existing_metadata.get("release_notes"),
        "source": "MUST Academic Registrar (timetable.must.ac.ug)",
        "total_sessions": len(teaching_result.entries),
        "content_hash": content_hash,
        "bundle_sha256": bundle_sha256,
        "last_updated": int(now_ms if now_ms is not None else time.time() * 1000),
    }
    new_meta["release_id"] = build_release_id(new_meta, content_hash)

    # Compare semantically (ignore last_updated/source/release_id/content_hash/bundle_sha256) so identical daily scrapes are no-ops
    def semantic_meta(m: dict[str, Any]) -> tuple[Any, ...]:
        return (
            m.get("version_label"),
            m.get("status"),
            bool(m.get("is_final")),
            m.get("draft_number"),
            m.get("academic_year"),
            m.get("semester"),
            m.get("total_sessions"),
        )

    def _index_entries_by_key(items: list[dict[str, Any]]) -> dict[str, dict[str, Any]] | None:
        indexed: dict[str, dict[str, Any]] = {}
        for item in items:
            key = item.get("natural_key")
            if not key or key in indexed:
                return None
            indexed[str(key)] = item
        return indexed

    incoming_by_key = _index_entries_by_key(teaching_result.entries)
    if incoming_by_key is None:
        notes.append("Rejected teaching scrape containing empty or duplicate natural_key values.")
        return existing_metadata, existing_entries, False, notes

    existing_by_key = _index_entries_by_key(existing_entries)
    if existing_by_key is not None:
        entries_same = existing_by_key == incoming_by_key
    else:
        entries_same = json.dumps(existing_entries, sort_keys=True) == json.dumps(
            teaching_result.entries, sort_keys=True
        )
    meta_same = semantic_meta(existing_metadata) == semantic_meta(new_meta)

    if entries_same and meta_same:
        notes.append("Teaching timetable is unchanged from committed assets.")
        return existing_metadata, existing_entries, False, notes

    notes.append(
        f"Updated teaching timetable to {new_meta['academic_year']} {new_meta['semester']} "
        f"{new_meta['version_label']} ({len(teaching_result.entries)} sessions)."
    )
    return new_meta, teaching_result.entries, True, notes


def classify_release_risk(
    existing_metadata: dict[str, Any],
    teaching_result: TeachingParseResult,
    teaching_diff: dict[str, Any] | None,
    calendar_changed: bool,
    teaching_changed: bool,
    notes: list[str],
    repairs: list[str],
    schema_aborted: bool = False,
) -> tuple[str, list[str]]:
    """
    Classify a sync run into UNCHANGED | GREEN | YELLOW | RED using strict safety rules.
    - RED: hard block (never publish automatically or via PR).
    - YELLOW: hold in a rolling PR for human review.
    - GREEN: safe to auto-promote.
    """
    red_reasons: list[str] = []
    yellow_reasons: list[str] = []

    if schema_aborted:
        red_reasons.append("Calendar schema validation failed.")

    for note in notes:
        low = note.lower()
        if (
            "rejected collapsed teaching scrape" in low
            or "duplicate natural_key" in low
            or "blocked draft regression" in low
            or "blocked incoming" in low
        ):
            red_reasons.append(note)
        elif "cross-check warning:" in low:
            yellow_reasons.append(note)
        elif "differs from active calendar" in low:
            yellow_reasons.append(note)
        elif "auto-synced uganda public holiday" in low:
            yellow_reasons.append(note)

    if teaching_result.non_empty_cells > 0:
        unparsed_ratio = teaching_result.unparsed_cells / teaching_result.non_empty_cells
        invalid_time_ratio = teaching_result.invalid_time_ranges / teaching_result.non_empty_cells
        if unparsed_ratio > 0.10:
            red_reasons.append(
                f"High unparsed cell ratio: {teaching_result.unparsed_cells}/{teaching_result.non_empty_cells} "
                f"({unparsed_ratio:.1%} > 10%)."
            )
        elif teaching_result.unparsed_cells > 0:
            yellow_reasons.append(
                f"Detected {teaching_result.unparsed_cells} unparsed non-empty teaching cell(s) "
                f"({unparsed_ratio:.1%})."
            )
        if invalid_time_ratio > 0.05:
            red_reasons.append(
                f"High invalid time-range ratio: {teaching_result.invalid_time_ranges}/{teaching_result.non_empty_cells} "
                f"({invalid_time_ratio:.1%} > 5%)."
            )
        elif teaching_result.invalid_time_ranges > 0:
            yellow_reasons.append(
                f"Detected {teaching_result.invalid_time_ranges} invalid time range(s) (end <= start)."
            )

    if red_reasons:
        return "RED", red_reasons

    if not calendar_changed and not teaching_changed:
        return "UNCHANGED", []

    if repairs:
        yellow_reasons.append(f"Applied {len(repairs)} outlier date repair(s).")

    if teaching_changed:
        existing_year = existing_metadata.get("academic_year")
        existing_sem = existing_metadata.get("semester")
        existing_draft = existing_metadata.get("draft_number")
        incoming_sem = (
            f"Semester {teaching_result.semester_number}"
            if teaching_result.semester_number in (1, 2)
            else existing_sem
        )
        term_changed = (
            (bool(teaching_result.academic_year) and bool(existing_year) and teaching_result.academic_year != existing_year)
            or (bool(incoming_sem) and bool(existing_sem) and incoming_sem != existing_sem)
        )
        if term_changed:
            yellow_reasons.append(
                f"Term rollover detected ({existing_year} {existing_sem} -> "
                f"{teaching_result.academic_year or existing_year} {incoming_sem})."
            )
        elif (
            not existing_metadata.get("is_final")
            and teaching_result.status == "DRAFT"
            and isinstance(existing_draft, int)
            and existing_draft >= 2
            and teaching_result.draft_number is None
        ):
            yellow_reasons.append(
                f"Incoming draft has no explicit draft number while active release is Draft {existing_draft}."
            )

        if teaching_diff:
            if teaching_diff["cohorts_removed"]:
                yellow_reasons.append(
                    f"Removed cohort(s): {', '.join(teaching_diff['cohorts_removed'][:6])}."
                )
            if teaching_diff["cohorts_added"]:
                yellow_reasons.append(
                    f"Added cohort(s): {', '.join(teaching_diff['cohorts_added'][:6])}."
                )
            if teaching_diff["cohort_drops"]:
                formatted = ", ".join(
                    f"{d['cohort']} ({d['before']}->{d['after']})"
                    for d in teaching_diff["cohort_drops"][:5]
                )
                yellow_reasons.append(f"Cohort session drop >20%: {formatted}.")
            if teaching_diff["existing_total"] > 0 and teaching_diff["change_ratio"] >= 0.15:
                yellow_reasons.append(
                    f"Large teaching diff: {teaching_diff['total_changed']}/{teaching_diff['existing_total']} "
                    f"({teaching_diff['change_ratio']:.1%} >= 15%)."
                )

    if yellow_reasons:
        return "YELLOW", yellow_reasons
    return "GREEN", ["All safety, completeness, monotonic version, and diff thresholds passed."]


# ---------------------------------------------------------------------------
# HTTP & atomic file I/O
# ---------------------------------------------------------------------------

class _PortalRedirectHandler(urllib.request.HTTPRedirectHandler):
    """Pin all redirects strictly to https://timetable.must.ac.ug."""

    def redirect_request(self, req: Any, fp: Any, code: int, msg: str, headers: Any, newurl: str) -> Any:
        parsed = urllib.parse.urlparse(newurl)
        if parsed.scheme != "https" or (parsed.hostname or "").lower() != PORTAL_HOST:
            raise urllib.error.HTTPError(
                newurl,
                code,
                f"Blocked off-origin or insecure redirect to {newurl}",
                headers,
                fp,
            )
        return super().redirect_request(req, fp, code, msg, headers, newurl)


def _decompress_gzip_bounded(raw: bytes, max_bytes: int) -> bytes:
    with gzip.GzipFile(fileobj=io.BytesIO(raw)) as gz:
        out = gz.read(max_bytes + 1)
    if len(out) > max_bytes:
        raise ValueError(f"Decompressed gzip stream exceeded {max_bytes} bytes")
    return out


def fetch_portal_html(url: str | None) -> tuple[str | None, str | None]:
    """Fetch HTML over HTTPS with origin-pinned redirects, bounded gzip, and size/timeout caps."""
    if not url:
        return None, "URL not available"
    parsed = urllib.parse.urlparse(url)
    if parsed.scheme != "https" or (parsed.hostname or "").lower() != PORTAL_HOST:
        return None, f"Refusing non-portal URL: {url}"

    req = urllib.request.Request(
        url,
        headers={
            "User-Agent": USER_AGENT,
            "Accept": "text/html,application/xhtml+xml;q=0.9,*/*;q=0.8",
        },
    )
    opener = urllib.request.build_opener(_PortalRedirectHandler())
    try:
        with opener.open(req, timeout=HTTP_TIMEOUT_SECONDS) as resp:
            status = getattr(resp, "status", 200)
            if status >= 400:
                return None, f"HTTP {status} for {url}"
            content_length = resp.headers.get("Content-Length")
            if content_length and content_length.isdigit() and int(content_length) > MAX_HTML_BYTES:
                return None, f"Response too large ({content_length} bytes) for {url}"
            raw = resp.read(MAX_HTML_BYTES + 1)
            if len(raw) > MAX_HTML_BYTES:
                return None, f"Response stream exceeded {MAX_HTML_BYTES} bytes for {url}"
            encoding = (resp.headers.get("Content-Encoding") or "").lower().strip()
            if encoding == "gzip":
                raw = _decompress_gzip_bounded(raw, MAX_HTML_BYTES)
            charset = resp.headers.get_content_charset() or "utf-8"
            return raw.decode(charset, errors="replace"), None
    except urllib.error.HTTPError as exc:
        return None, f"HTTP {exc.code} for {url}"
    except Exception as exc:
        return None, f"Fetch failed for {url}: {exc}"


def read_local_html(path: Path) -> tuple[str | None, str | None]:
    try:
        return path.read_text(encoding="utf-8", errors="replace"), None
    except Exception as exc:
        return None, f"Failed reading {path}: {exc}"


def atomic_write_json(path: Path, data: Any) -> None:
    payload = serialize_json_payload(data)
    path.parent.mkdir(parents=True, exist_ok=True)
    fd, tmp_name = tempfile.mkstemp(prefix=f".{path.name}.", dir=str(path.parent))
    try:
        with os.fdopen(fd, "w", encoding="utf-8") as fh:
            fh.write(payload)
        os.replace(tmp_name, path)
    except Exception:
        if os.path.exists(tmp_name):
            os.unlink(tmp_name)
        raise


def write_json_pair_atomic(first_path: Path, first_data: Any, second_path: Path, second_data: Any) -> None:
    """Write two interdependent JSON files with rollback of the first if the second replace fails."""
    first_backup = first_path.read_bytes() if first_path.exists() else None
    first_replaced = False
    try:
        atomic_write_json(first_path, first_data)
        first_replaced = True
        atomic_write_json(second_path, second_data)
    except Exception:
        if first_replaced:
            if first_backup is not None:
                fd, tmp_name = tempfile.mkstemp(prefix=f".{first_path.name}.rb.", dir=str(first_path.parent))
                try:
                    with os.fdopen(fd, "wb") as fh:
                        fh.write(first_backup)
                    os.replace(tmp_name, first_path)
                except Exception:
                    if os.path.exists(tmp_name):
                        os.unlink(tmp_name)
            elif first_path.exists():
                first_path.unlink()
        raise


def build_markdown_summary(report: dict[str, Any]) -> str:
    risk_tier = report.get("risk_tier", "UNCHANGED")
    lines = [
        "### MUST Portal Sync Summary",
        "",
        "| Check | Status | Details |",
        "|---|---|---|",
        f"| Release decision | **`{risk_tier}`** | {report.get('release_id') or 'no release change'} |",
        f"| Exam timetable | `{report['exam_status']}` | {report['exam_detail']} |",
        f"| Monitoring team cross-check | `{report['monitoring_status']}` | {report['monitoring_detail']} |",
        f"| Teaching timetable | `{report['teaching_status']}` | {report['teaching_detail']} |",
        f"| Calendar asset changed | `{'yes' if report['calendar_changed'] else 'no'}` | `academic_calendar.json` |",
        f"| Timetable assets changed | `{'yes' if report['teaching_changed'] else 'no'}` | `timetable_metadata.json`, `timetable_export.json` |",
    ]
    if report.get("risk_reasons"):
        lines.extend(["", f"#### Gate Evaluation (`{risk_tier}`)", ""])
        for reason in report["risk_reasons"]:
            lines.append(f"- {reason}")
    diff = report.get("diff")
    if diff:
        lines.extend([
            "",
            "#### Teaching Diff Summary",
            "",
            f"- Sessions: {diff['existing_total']} → {diff['incoming_total']} "
            f"(+{diff['added_count']} added, -{diff['removed_count']} removed, ~{diff['changed_count']} modified; "
            f"{diff['change_ratio']:.1%} churn)",
        ])
        if diff.get("cohorts_added"):
            lines.append(f"- Cohorts added: {', '.join(diff['cohorts_added'])}")
        if diff.get("cohorts_removed"):
            lines.append(f"- Cohorts removed: {', '.join(diff['cohorts_removed'])}")
        if diff.get("sample_changes"):
            lines.append("- Sample changes:")
            for s in diff["sample_changes"][:10]:
                lines.append(f"  - `{s}`")
    if report.get("unparsed_samples"):
        lines.extend(["", "#### Unparsed Teaching Cells (Sample)", ""])
        for sample in report["unparsed_samples"]:
            lines.append(f"- `{sample}`")
    if report["repairs"]:
        lines.extend(["", "#### Outlier Date Repairs", ""])
        for item in report["repairs"]:
            lines.append(f"- {item}")
    if report["notes"]:
        lines.extend(["", "#### Notes & Warnings", ""])
        for note in report["notes"]:
            lines.append(f"- {note}")
    return "\n".join(lines) + "\n"


def run_sync(args: argparse.Namespace) -> int:
    assets_dir: Path = args.assets_dir
    calendar_path = assets_dir / "academic_calendar.json"
    metadata_path = assets_dir / "timetable_metadata.json"
    export_path = assets_dir / "timetable_export.json"

    if not calendar_path.exists():
        print(f"ERROR: Missing {calendar_path}", file=sys.stderr)
        return 1

    existing_calendar = json.loads(calendar_path.read_text(encoding="utf-8"))
    existing_metadata = json.loads(metadata_path.read_text(encoding="utf-8")) if metadata_path.exists() else {}
    existing_entries = json.loads(export_path.read_text(encoding="utf-8")) if export_path.exists() else []

    notes: list[str] = []
    repairs: list[str] = []

    # 1. Portal root discovery
    if args.root_file:
        root_html, root_err = read_local_html(args.root_file)
    else:
        root_html, root_err = fetch_portal_html(PORTAL_BASE_URL)
    if root_err:
        notes.append(f"Portal root: {root_err}")
    discovered = discover_portal_links(root_html)
    notes.extend(discovered.warnings)

    # 2. Primary exam timetable
    exam_html: str | None = None
    exam_err: str | None = None
    if args.exam_file:
        exam_html, exam_err = read_local_html(args.exam_file)
    elif discovered.exam_url:
        exam_html, exam_err = fetch_portal_html(discovered.exam_url)
    else:
        exam_err = "No active exam link on portal root"
    if exam_err:
        notes.append(f"Exam page: {exam_err}")
    exam_result = parse_exam_html(exam_html)
    repairs.extend(exam_result.repairs)
    notes.extend(exam_result.warnings)

    # 3. Monitoring team cross-check
    monitoring_html: str | None = None
    monitoring_err: str | None = None
    if args.monitoring_file:
        monitoring_html, monitoring_err = read_local_html(args.monitoring_file)
    elif discovered.monitoring_url:
        monitoring_html, monitoring_err = fetch_portal_html(discovered.monitoring_url)
    else:
        monitoring_err = "No active monitoring team link on portal root"
    if monitoring_err:
        notes.append(f"Monitoring page: {monitoring_err}")
    monitoring_result = parse_exam_html(monitoring_html) if monitoring_html else None
    if monitoring_result:
        repairs.extend(f"[monitoring] {r}" for r in monitoring_result.repairs)
        notes.extend(f"[monitoring] {w}" for w in monitoring_result.warnings)

    merged_calendar, calendar_changed, merge_notes = merge_exam_into_calendar(
        existing_calendar=existing_calendar,
        exam_result=exam_result,
        monitoring_result=monitoring_result,
    )
    notes.extend(merge_notes)

    merged_calendar, holidays_changed, holiday_notes = merge_uganda_holidays_into_calendar(
        existing_calendar=merged_calendar,
    )
    if holidays_changed:
        calendar_changed = True
    notes.extend(holiday_notes)

    schema_aborted = False
    if calendar_changed:
        schema_errors = validate_calendar_schema(merged_calendar)
        if schema_errors:
            msg = f"Aborted calendar write due to schema errors: {'; '.join(schema_errors)}"
            notes.append(msg)
            print(f"::warning::{msg}", file=sys.stderr)
            calendar_changed = False
            schema_aborted = True

    # 4. Teaching timetable
    teaching_changed = False
    teaching_result = TeachingParseResult()
    teaching_diff: dict[str, Any] | None = None
    new_meta = existing_metadata
    new_entries = existing_entries
    if not args.skip_teaching_export:
        if args.teaching_file:
            teaching_html, teaching_err = read_local_html(args.teaching_file)
        else:
            teaching_html, teaching_err = fetch_portal_html(discovered.teaching_url)
        if teaching_err:
            notes.append(f"Teaching page: {teaching_err}")
        teaching_result = parse_teaching_html(teaching_html)
        notes.extend(teaching_result.warnings)
        new_meta, new_entries, teaching_changed, teach_notes = evaluate_teaching_update(
            existing_metadata=existing_metadata,
            existing_entries=existing_entries,
            teaching_result=teaching_result,
            allow_shrink=args.allow_shrink,
        )
        notes.extend(teach_notes)
        if teaching_changed:
            teaching_diff = compute_teaching_diff(existing_entries, new_entries)

    risk_tier, risk_reasons = classify_release_risk(
        existing_metadata=existing_metadata,
        teaching_result=teaching_result,
        teaching_diff=teaching_diff,
        calendar_changed=calendar_changed,
        teaching_changed=teaching_changed,
        notes=notes,
        repairs=repairs,
        schema_aborted=schema_aborted,
    )

    if risk_tier != "RED" and not args.dry_run:
        if calendar_changed:
            atomic_write_json(calendar_path, merged_calendar)
        if teaching_changed:
            write_json_pair_atomic(export_path, new_entries, metadata_path, new_meta)

    if root_err and not args.root_file:
        print(f"::warning::Portal root fetch failed: {root_err}", file=sys.stderr)

    content_hash = new_meta.get("content_hash") if teaching_changed else existing_metadata.get("content_hash")
    bundle_sha256 = new_meta.get("bundle_sha256") if teaching_changed else existing_metadata.get("bundle_sha256")
    release_id = new_meta.get("release_id") if teaching_changed else existing_metadata.get("release_id")

    report = {
        "risk_tier": risk_tier,
        "risk_reasons": risk_reasons,
        "release_id": release_id,
        "content_hash": content_hash,
        "bundle_sha256": bundle_sha256,
        "exam_status": exam_result.status,
        "exam_detail": (
            f"{exam_result.exam_start} – {exam_result.exam_end} ({exam_result.table_count} tables)"
            if exam_result.exam_start
            else "No published exam dates"
        ),
        "monitoring_status": monitoring_result.status if monitoring_result else "UNAVAILABLE",
        "monitoring_detail": (
            f"{monitoring_result.exam_start} – {monitoring_result.exam_end} ({monitoring_result.table_count} tables)"
            if monitoring_result and monitoring_result.exam_start
            else "Unavailable / not published"
        ),
        "teaching_status": teaching_result.status if not args.skip_teaching_export else "SKIPPED",
        "teaching_detail": (
            f"{len(teaching_result.entries)} entries ({teaching_result.table_count} tables, "
            f"{teaching_result.unparsed_cells} unparsed)"
            if not args.skip_teaching_export
            else "Skipped by flag"
        ),
        "calendar_changed": calendar_changed,
        "teaching_changed": teaching_changed,
        "diff": teaching_diff,
        "unparsed_cells": teaching_result.unparsed_cells,
        "non_empty_cells": teaching_result.non_empty_cells,
        "unparsed_samples": teaching_result.unparsed_samples,
        "invalid_time_ranges": teaching_result.invalid_time_ranges,
        "repairs": repairs,
        "notes": notes,
    }

    summary_md = build_markdown_summary(report)
    print(summary_md)

    if args.summary_file:
        args.summary_file.parent.mkdir(parents=True, exist_ok=True)
        with args.summary_file.open("a", encoding="utf-8") as fh:
            fh.write(summary_md)

    if args.decision_file:
        atomic_write_json(args.decision_file, report)

    return 2 if schema_aborted else 0


def main(argv: list[str] | None = None) -> int:
    ap = argparse.ArgumentParser(description="Sync MUST academic calendar & timetable JSON assets.")
    ap.add_argument("--assets-dir", type=Path, default=DEFAULT_ASSETS_DIR)
    ap.add_argument("--dry-run", action="store_true", help="Parse and report without modifying files.")
    ap.add_argument("--summary-file", type=Path, default=None, help="Append Markdown summary to file.")
    ap.add_argument("--decision-file", type=Path, default=None, help="Write machine-readable JSON decision report.")
    ap.add_argument("--root-file", type=Path, default=None, help="Local HTML fixture for portal root.")
    ap.add_argument("--exam-file", type=Path, default=None, help="Local HTML fixture for exam timetable.")
    ap.add_argument(
        "--monitoring-file", type=Path, default=None, help="Local HTML fixture for monitoring team page."
    )
    ap.add_argument("--teaching-file", type=Path, default=None, help="Local HTML fixture for teaching page.")
    ap.add_argument("--skip-teaching-export", action="store_true", help="Skip teaching HTML parsing.")
    ap.add_argument("--allow-shrink", action="store_true", help="Allow fewer than 50%% of existing entries.")
    args = ap.parse_args(argv)
    return run_sync(args)


if __name__ == "__main__":
    sys.exit(main())
