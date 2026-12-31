#!/usr/bin/env python3
"""
Publish and roll back Lectures timetable release triggers and academic calendar
documents in Cloud Firestore via the REST API.

Authentication uses the FIREBASE_SERVICE_ACCOUNT_BASE64 environment variable
(base64-encoded service account JSON). Credentials and tokens are never logged.

Document layout:
  - /timetable/calendar              Calendar JSON payload (written first)
  - /timetable/metadata              Active release trigger (written last)
  - /timetable_releases/previous     Snapshot of prior active metadata
  - /timetable_releases/<release_id> Immutable metadata archive per release

Usage:
    python3 tools/publish_firestore_timetable.py --mode publish \
        --assets-dir app/src/main/assets \
        --bundle-url https://raw.githubusercontent.com/<owner>/<repo>/<sha>/app/src/main/assets/timetable_export.json

    python3 tools/publish_firestore_timetable.py --mode rollback [--release-id <id>] [--dry-run]
"""
from __future__ import annotations

import argparse
import base64
import binascii
import hashlib
import json
import math
import os
import re
import sys
import time
import urllib.error
import urllib.parse
import urllib.request
from pathlib import Path
from typing import Any, Callable, Protocol

SCRIPT_DIR = Path(__file__).resolve().parent
if str(SCRIPT_DIR) not in sys.path:
    sys.path.insert(0, str(SCRIPT_DIR))

import sync_must_portal as sync  # noqa: E402

DEFAULT_ASSETS_DIR = SCRIPT_DIR.parent / "app" / "src" / "main" / "assets"
DEFAULT_DATABASE_ID = "(default)"
DATASTORE_SCOPE = "https://www.googleapis.com/auth/datastore"
MAX_BUNDLE_BYTES = 10 * 1024 * 1024  # 10 MB
USER_AGENT = "Lectures-Android-FirestorePublisher/1.0"
SAFE_DOC_ID_RE = re.compile(r"^[A-Za-z0-9._-]+$")
ARCHIVE_META_KEY = "archived_at"


class PublishError(RuntimeError):
    """Raised when validation, verification, authentication, or Firestore I/O fails."""


class FirestoreClient(Protocol):
    def get_document(self, doc_path: str) -> dict[str, Any] | None: ...
    def set_document(self, doc_path: str, data: dict[str, Any]) -> None: ...


# ---------------------------------------------------------------------------
# Firestore REST value encoding / decoding
# ---------------------------------------------------------------------------

def to_firestore_value(value: Any) -> dict[str, Any]:
    if value is None:
        return {"nullValue": None}
    if isinstance(value, bool):
        return {"booleanValue": value}
    if isinstance(value, int):
        return {"integerValue": str(value)}
    if isinstance(value, float):
        if math.isnan(value) or math.isinf(value):
            raise PublishError(f"Unsupported non-finite float value: {value}")
        return {"doubleValue": value}
    if isinstance(value, str):
        return {"stringValue": value}
    if isinstance(value, list):
        return {"arrayValue": {"values": [to_firestore_value(item) for item in value]}}
    if isinstance(value, dict):
        return {
            "mapValue": {
                "fields": {str(k): to_firestore_value(v) for k, v in value.items()}
            }
        }
    raise PublishError(f"Unsupported Firestore value type: {type(value).__name__}")


def from_firestore_value(encoded: dict[str, Any]) -> Any:
    if "nullValue" in encoded:
        return None
    if "booleanValue" in encoded:
        return bool(encoded["booleanValue"])
    if "integerValue" in encoded:
        return int(encoded["integerValue"])
    if "doubleValue" in encoded:
        return float(encoded["doubleValue"])
    if "stringValue" in encoded:
        return str(encoded["stringValue"])
    if "timestampValue" in encoded:
        return str(encoded["timestampValue"])
    if "arrayValue" in encoded:
        values = encoded["arrayValue"].get("values", [])
        return [from_firestore_value(v) for v in values]
    if "mapValue" in encoded:
        fields = encoded["mapValue"].get("fields", {})
        return {k: from_firestore_value(v) for k, v in fields.items()}
    return None


def dict_to_firestore_fields(data: dict[str, Any]) -> dict[str, Any]:
    return {str(k): to_firestore_value(v) for k, v in data.items()}


def firestore_fields_to_dict(fields: dict[str, Any]) -> dict[str, Any]:
    return {k: from_firestore_value(v) for k, v in fields.items()}


# ---------------------------------------------------------------------------
# Service account decoding & REST client
# ---------------------------------------------------------------------------

def decode_service_account(b64_value: str | None) -> dict[str, Any]:
    """Decode base64-encoded service account JSON without exposing secret contents in errors."""
    if not b64_value or not b64_value.strip():
        raise PublishError("FIREBASE_SERVICE_ACCOUNT_BASE64 is missing or empty.")
    compact = "".join(b64_value.split())
    try:
        raw_bytes = base64.b64decode(compact, validate=True)
        parsed = json.loads(raw_bytes.decode("utf-8"))
    except (binascii.Error, UnicodeDecodeError, json.JSONDecodeError) as exc:
        raise PublishError(
            f"FIREBASE_SERVICE_ACCOUNT_BASE64 could not be decoded as valid JSON ({type(exc).__name__})."
        ) from None

    if not isinstance(parsed, dict):
        raise PublishError("Decoded service account payload must be a JSON object.")
    project_id = parsed.get("project_id")
    if not isinstance(project_id, str) or not project_id.strip():
        raise PublishError("Service account JSON is missing a non-empty 'project_id'.")
    if not parsed.get("private_key") or not parsed.get("client_email"):
        raise PublishError("Service account JSON is missing required credential fields.")
    return parsed


class FirestoreRestClient:
    """Minimal Cloud Firestore REST v1 client authenticated via google-auth."""

    def __init__(
        self,
        service_account_info: dict[str, Any],
        database_id: str = DEFAULT_DATABASE_ID,
        timeout: int = 30,
    ) -> None:
        try:
            from google.auth.transport.requests import Request as GoogleAuthRequest
            from google.oauth2 import service_account
        except ImportError as exc:
            raise PublishError(
                "Missing 'google-auth' dependency. Install with: pip install google-auth"
            ) from exc

        self.project_id = str(service_account_info["project_id"]).strip()
        self.database_id = database_id
        self.timeout = timeout
        self._creds = service_account.Credentials.from_service_account_info(
            service_account_info,
            scopes=[DATASTORE_SCOPE],
        )
        self._auth_request = GoogleAuthRequest()
        self._base_url = (
            f"https://firestore.googleapis.com/v1/projects/{urllib.parse.quote(self.project_id, safe='')}"
            f"/databases/{urllib.parse.quote(self.database_id, safe='()')}/documents"
        )

    def _access_token(self) -> str:
        if not self._creds.valid or not self._creds.token:
            self._creds.refresh(self._auth_request)
        if not self._creds.token:
            raise PublishError("Failed to obtain OAuth access token for Firestore.")
        return str(self._creds.token)

    def _doc_url(self, doc_path: str) -> str:
        cleaned = doc_path.strip("/")
        encoded = "/".join(urllib.parse.quote(part, safe="") for part in cleaned.split("/"))
        return f"{self._base_url}/{encoded}"

    def get_document(self, doc_path: str) -> dict[str, Any] | None:
        req = urllib.request.Request(
            self._doc_url(doc_path),
            headers={
                "Authorization": f"Bearer {self._access_token()}",
                "Accept": "application/json",
                "User-Agent": USER_AGENT,
            },
            method="GET",
        )
        try:
            with urllib.request.urlopen(req, timeout=self.timeout) as resp:
                payload = json.loads(resp.read().decode("utf-8"))
        except urllib.error.HTTPError as exc:
            if exc.code == 404:
                return None
            detail = exc.read().decode("utf-8", errors="replace")[:300]
            raise PublishError(f"Firestore GET {doc_path} failed (HTTP {exc.code}): {detail}") from None
        except urllib.error.URLError as exc:
            raise PublishError(f"Firestore GET {doc_path} network error: {exc.reason}") from None

        fields = payload.get("fields", {})
        return firestore_fields_to_dict(fields) if isinstance(fields, dict) else {}

    def set_document(self, doc_path: str, data: dict[str, Any]) -> None:
        body = json.dumps({"fields": dict_to_firestore_fields(data)}, ensure_ascii=False).encode("utf-8")
        req = urllib.request.Request(
            self._doc_url(doc_path),
            data=body,
            headers={
                "Authorization": f"Bearer {self._access_token()}",
                "Content-Type": "application/json; charset=utf-8",
                "Accept": "application/json",
                "User-Agent": USER_AGENT,
            },
            method="PATCH",
        )
        try:
            with urllib.request.urlopen(req, timeout=self.timeout) as resp:
                resp.read()
        except urllib.error.HTTPError as exc:
            detail = exc.read().decode("utf-8", errors="replace")[:300]
            raise PublishError(f"Firestore PATCH {doc_path} failed (HTTP {exc.code}): {detail}") from None
        except urllib.error.URLError as exc:
            raise PublishError(f"Firestore PATCH {doc_path} network error: {exc.reason}") from None


# ---------------------------------------------------------------------------
# Validation & live bundle integrity verification
# ---------------------------------------------------------------------------

def _normalize_sha256(value: str) -> str:
    cleaned = value.strip().lower()
    if cleaned.startswith("sha256:"):
        return cleaned
    return f"sha256:{cleaned}"


def _is_allowed_bundle_url(url: str) -> bool:
    parsed = urllib.parse.urlparse(url.strip())
    if parsed.scheme == "https" and bool(parsed.hostname):
        return True
    if parsed.scheme == "http" and parsed.hostname in ("localhost", "127.0.0.1"):
        return True
    return False


def _validate_doc_id(doc_id: str) -> str:
    cleaned = doc_id.strip()
    if not cleaned or not SAFE_DOC_ID_RE.fullmatch(cleaned) or cleaned in (".", ".."):
        raise PublishError(f"Invalid release document ID: {doc_id!r}")
    return cleaned


def verify_bundle_url_sha256(
    url: str,
    expected_sha256: str,
    timeout: int = 30,
    retries: int = 5,
    backoff_seconds: float = 3.0,
) -> str:
    """Download bundle URL bytes and verify exact SHA-256 before publishing metadata."""
    if not _is_allowed_bundle_url(url):
        raise PublishError(f"Bundle URL must use HTTPS (or localhost for tests): {url}")
    expected = _normalize_sha256(expected_sha256)
    last_error = "no attempts executed"

    for attempt in range(1, max(1, retries) + 1):
        try:
            req = urllib.request.Request(
                url,
                headers={"Accept": "application/json", "User-Agent": USER_AGENT},
                method="GET",
            )
            with urllib.request.urlopen(req, timeout=timeout) as resp:
                if resp.status != 200:
                    last_error = f"HTTP {resp.status}"
                else:
                    raw = resp.read(MAX_BUNDLE_BYTES + 1)
                    if len(raw) > MAX_BUNDLE_BYTES:
                        raise PublishError(f"Bundle exceeds maximum size ({MAX_BUNDLE_BYTES} bytes).")
                    actual = f"sha256:{hashlib.sha256(raw).hexdigest()}"
                    if actual == expected:
                        return actual
                    last_error = f"SHA-256 mismatch (expected {expected}, got {actual})"
        except urllib.error.HTTPError as exc:
            last_error = f"HTTP {exc.code}"
        except urllib.error.URLError as exc:
            last_error = f"network error: {exc.reason}"

        if attempt < retries and backoff_seconds > 0:
            time.sleep(backoff_seconds)

    raise PublishError(f"Live bundle verification failed for {url} after {retries} attempt(s): {last_error}")


def load_and_validate_assets(
    assets_dir: Path,
    validate_calendar: bool = True,
    validate_teaching: bool = True,
) -> tuple[dict[str, Any] | None, dict[str, Any] | None]:
    """Validate local JSON assets and return (calendar_doc, metadata_doc)."""
    calendar_doc: dict[str, Any] | None = None
    metadata_doc: dict[str, Any] | None = None

    if validate_calendar:
        cal_path = assets_dir / "academic_calendar.json"
        if not cal_path.is_file():
            raise PublishError(f"Missing calendar asset: {cal_path}")
        raw_cal = cal_path.read_text(encoding="utf-8")
        cal_obj = json.loads(raw_cal)
        if not isinstance(cal_obj, dict):
            raise PublishError("academic_calendar.json must be a JSON object.")
        cal_errors = sync.validate_calendar_schema(cal_obj)
        if cal_errors:
            raise PublishError(f"academic_calendar.json schema invalid: {'; '.join(cal_errors)}")
        calendar_doc = {
            "raw_json": raw_cal,
            "academic_year": str(cal_obj.get("academic_year", "")),
            "last_updated": int(cal_obj.get("last_updated") or int(time.time() * 1000)),
        }

    if validate_teaching:
        meta_path = assets_dir / "timetable_metadata.json"
        export_path = assets_dir / "timetable_export.json"
        if not meta_path.is_file():
            raise PublishError(f"Missing metadata asset: {meta_path}")
        if not export_path.is_file():
            raise PublishError(f"Missing timetable export asset: {export_path}")

        meta_obj = json.loads(meta_path.read_text(encoding="utf-8"))
        if not isinstance(meta_obj, dict):
            raise PublishError("timetable_metadata.json must be a JSON object.")

        raw_export_bytes = export_path.read_bytes()
        entries = json.loads(raw_export_bytes.decode("utf-8"))
        if not isinstance(entries, list) or not entries:
            raise PublishError("timetable_export.json must be a non-empty list.")

        keys = [str(e.get("natural_key", "")) for e in entries if isinstance(e, dict)]
        if len(keys) != len(entries) or any(not k or "/" in k for k in keys):
            raise PublishError("timetable_export.json contains invalid or '/' natural_key values.")
        if len(keys) != len(set(keys)):
            raise PublishError("timetable_export.json contains duplicate natural_key values.")
        if meta_obj.get("total_sessions") != len(entries):
            raise PublishError(
                f"total_sessions mismatch: metadata={meta_obj.get('total_sessions')} export={len(entries)}"
            )

        actual_bundle_sha = f"sha256:{hashlib.sha256(raw_export_bytes).hexdigest()}"
        declared_bundle_sha = meta_obj.get("bundle_sha256")
        if declared_bundle_sha:
            if _normalize_sha256(str(declared_bundle_sha)) != actual_bundle_sha:
                raise PublishError(
                    f"timetable_export.json bundle_sha256 mismatch: "
                    f"metadata={declared_bundle_sha} file={actual_bundle_sha}"
                )
        else:
            meta_obj["bundle_sha256"] = actual_bundle_sha

        content_hash = meta_obj.get("content_hash") or sync.compute_entries_hash(entries)
        release_id = meta_obj.get("release_id") or sync.build_release_id(meta_obj, str(content_hash))

        metadata_doc = {
            "schema_version": int(meta_obj.get("schema_version") or 1),
            "release_id": str(release_id),
            "version_label": str(meta_obj.get("version_label") or "Final Timetable"),
            "status": str(meta_obj.get("status") or ("Official Final" if meta_obj.get("is_final") else "Draft")),
            "is_final": bool(meta_obj.get("is_final", False)),
            "draft_number": int(meta_obj["draft_number"]) if isinstance(meta_obj.get("draft_number"), int) else None,
            "academic_year": str(meta_obj.get("academic_year") or ""),
            "semester": str(meta_obj.get("semester") or ""),
            "release_notes": str(meta_obj.get("release_notes") or ""),
            "source": str(meta_obj.get("source") or "MUST Academic Registrar (timetable.must.ac.ug)"),
            "total_sessions": len(entries),
            "content_hash": str(content_hash),
            "bundle_sha256": actual_bundle_sha,
            "bundle_url": meta_obj.get("bundle_url"),
            "previous_release_id": meta_obj.get("previous_release_id"),
            "last_updated": int(meta_obj.get("last_updated") or int(time.time() * 1000)),
        }

    return calendar_doc, metadata_doc


# ---------------------------------------------------------------------------
# Publish & Rollback operations
# ---------------------------------------------------------------------------

def _archive_snapshot(
    client: FirestoreClient,
    doc: dict[str, Any],
    now_ms: int,
    also_set_previous: bool = True,
) -> str | None:
    snapshot = dict(doc)
    snapshot[ARCHIVE_META_KEY] = now_ms
    rel_id = doc.get("release_id")
    if isinstance(rel_id, str) and rel_id.strip():
        safe_id = _validate_doc_id(rel_id)
        client.set_document(f"timetable_releases/{safe_id}", snapshot)
    if also_set_previous:
        client.set_document("timetable_releases/previous", snapshot)
    return str(rel_id).strip() if isinstance(rel_id, str) and rel_id.strip() else None


def publish_release(
    client: FirestoreClient | None,
    assets_dir: Path,
    bundle_url: str | None = None,
    calendar_changed: bool = True,
    teaching_changed: bool = True,
    dry_run: bool = False,
    verify_fn: Callable[[str, str], str] = verify_bundle_url_sha256,
    now_ms: int | None = None,
) -> dict[str, Any]:
    """
    Publish calendar and/or timetable release trigger to Firestore in safe order:
      1. Validate local JSON assets and raw bundle SHA-256.
      2. If teaching_changed and bundle_url is provided, verify live URL bytes match bundle_sha256.
      3. Write /timetable/calendar first (if calendar_changed).
      4. Archive prior /timetable/metadata to /timetable_releases/ and write /timetable/metadata last.
    """
    ts = int(now_ms if now_ms is not None else time.time() * 1000)
    calendar_doc, metadata_doc = load_and_validate_assets(
        assets_dir=assets_dir,
        validate_calendar=calendar_changed,
        validate_teaching=teaching_changed,
    )

    if metadata_doc is not None and bundle_url:
        if not _is_allowed_bundle_url(bundle_url):
            raise PublishError(f"Bundle URL must use HTTPS (or localhost for tests): {bundle_url}")
        metadata_doc["bundle_url"] = bundle_url.strip()
        if not dry_run:
            verify_fn(metadata_doc["bundle_url"], metadata_doc["bundle_sha256"])

    result: dict[str, Any] = {
        "mode": "publish",
        "dry_run": dry_run,
        "calendar_published": False,
        "metadata_published": False,
        "release_id": metadata_doc["release_id"] if metadata_doc else None,
        "previous_release_id": None,
        "bundle_url": metadata_doc["bundle_url"] if metadata_doc else None,
        "bundle_sha256": metadata_doc["bundle_sha256"] if metadata_doc else None,
        "notes": [],
    }

    if not calendar_changed and not teaching_changed:
        result["notes"].append("No calendar or teaching changes requested; nothing published.")
        return result

    if dry_run:
        if calendar_doc is not None:
            result["notes"].append("Dry run: validated /timetable/calendar payload.")
        if metadata_doc is not None:
            result["notes"].append(
                f"Dry run: validated /timetable/metadata release {metadata_doc['release_id']} "
                f"({metadata_doc['total_sessions']} sessions)."
            )
        return result

    if client is None:
        raise PublishError("Firestore client is required when dry_run is false.")

    # Step 1: Write calendar before metadata trigger.
    if calendar_doc is not None:
        client.set_document("timetable/calendar", calendar_doc)
        result["calendar_published"] = True

    # Step 2: Archive prior metadata, archive new release metadata, write /timetable/metadata last.
    if metadata_doc is not None:
        current_meta = client.get_document("timetable/metadata")
        if current_meta:
            current_release_id = current_meta.get("release_id")
            if current_release_id != metadata_doc["release_id"]:
                archived_id = _archive_snapshot(client, current_meta, ts, also_set_previous=True)
                if archived_id:
                    metadata_doc["previous_release_id"] = archived_id
                    result["previous_release_id"] = archived_id
            elif current_meta.get("previous_release_id") and not metadata_doc.get("previous_release_id"):
                metadata_doc["previous_release_id"] = current_meta["previous_release_id"]
                result["previous_release_id"] = current_meta["previous_release_id"]

        _archive_snapshot(client, metadata_doc, ts, also_set_previous=False)
        client.set_document("timetable/metadata", metadata_doc)
        result["metadata_published"] = True

    return result


def rollback_release(
    client: FirestoreClient | None,
    target_release_id: str | None = None,
    dry_run: bool = False,
    verify_fn: Callable[[str, str], str] = verify_bundle_url_sha256,
    now_ms: int | None = None,
) -> dict[str, Any]:
    """
    Restore /timetable/metadata from /timetable_releases/<release_id> or /timetable_releases/previous.
    Preserves the currently active metadata in /timetable_releases/previous so rollback is reversible.
    """
    ts = int(now_ms if now_ms is not None else time.time() * 1000)
    if client is None:
        raise PublishError("Firestore client is required for rollback.")

    source_doc_path = (
        f"timetable_releases/{_validate_doc_id(target_release_id)}"
        if target_release_id and target_release_id.strip()
        else "timetable_releases/previous"
    )
    target_meta = client.get_document(source_doc_path)
    if not target_meta:
        raise PublishError(f"Rollback snapshot not found: /{source_doc_path}")

    current_meta = client.get_document("timetable/metadata")
    notes: list[str] = []

    restored = {k: v for k, v in target_meta.items() if k != ARCHIVE_META_KEY}
    target_bundle_url = restored.get("bundle_url")
    target_bundle_sha = restored.get("bundle_sha256")
    if target_bundle_url and target_bundle_sha:
        verify_fn(str(target_bundle_url), str(target_bundle_sha))
    elif not target_bundle_url:
        notes.append(
            "Target snapshot has no commit-pinned bundle_url; clients will fall back to default branch URL."
        )

    if current_meta:
        same_term = (
            current_meta.get("academic_year") == restored.get("academic_year")
            and current_meta.get("semester") == restored.get("semester")
        )
        if same_term and bool(current_meta.get("is_final")) and not bool(restored.get("is_final")):
            notes.append(
                "Warning: target is a DRAFT release while active release is FINAL for the same term. "
                "Android clients enforce a same-term FINAL -> DRAFT downgrade block."
            )

    current_ts = int(current_meta.get("last_updated") or 0) if current_meta else 0
    restored["last_updated"] = max(ts, current_ts + 1)
    if current_meta and current_meta.get("release_id"):
        if current_meta["release_id"] != restored.get("release_id"):
            restored["previous_release_id"] = str(current_meta["release_id"])

    result: dict[str, Any] = {
        "mode": "rollback",
        "dry_run": dry_run,
        "source_doc": source_doc_path,
        "restored_release_id": restored.get("release_id"),
        "replaced_release_id": current_meta.get("release_id") if current_meta else None,
        "bundle_url": restored.get("bundle_url"),
        "notes": notes,
    }

    if dry_run:
        notes.append("Dry run: verified target snapshot without modifying /timetable/metadata.")
        return result

    if current_meta and current_meta.get("release_id") != restored.get("release_id"):
        _archive_snapshot(client, current_meta, ts, also_set_previous=True)

    client.set_document("timetable/metadata", restored)
    return result


# ---------------------------------------------------------------------------
# CLI
# ---------------------------------------------------------------------------

def _parse_bool(value: str) -> bool:
    normalized = value.strip().lower()
    if normalized in ("true", "1", "yes"):
        return True
    if normalized in ("false", "0", "no"):
        return False
    raise argparse.ArgumentTypeError(f"Expected boolean string, got {value!r}")


def _format_summary(result: dict[str, Any]) -> str:
    lines = [f"### Firestore {result['mode'].capitalize()} Summary"]
    if result.get("dry_run"):
        lines.append("- **Mode:** Dry run (no writes executed)")
    if result["mode"] == "publish":
        lines.append(f"- **Calendar written:** `{result['calendar_published']}`")
        lines.append(f"- **Metadata written:** `{result['metadata_published']}`")
        if result.get("release_id"):
            lines.append(f"- **Release ID:** `{result['release_id']}`")
        if result.get("previous_release_id"):
            lines.append(f"- **Previous release archived:** `{result['previous_release_id']}`")
        if result.get("bundle_url"):
            lines.append(f"- **Bundle URL:** `{result['bundle_url']}`")
        if result.get("bundle_sha256"):
            lines.append(f"- **Bundle SHA-256:** `{result['bundle_sha256']}`")
    else:
        lines.append(f"- **Source snapshot:** `/{result['source_doc']}`")
        lines.append(f"- **Replaced release:** `{result.get('replaced_release_id')}`")
        lines.append(f"- **Restored release:** `{result.get('restored_release_id')}`")
        if result.get("bundle_url"):
            lines.append(f"- **Bundle URL:** `{result['bundle_url']}`")

    for note in result.get("notes", []):
        lines.append(f"- {note}")
    return "\n".join(lines) + "\n"


def main(argv: list[str] | None = None) -> int:
    ap = argparse.ArgumentParser(description="Publish or roll back Lectures Firestore timetable documents.")
    ap.add_argument("--mode", choices=("publish", "rollback"), default="publish")
    ap.add_argument("--assets-dir", type=Path, default=DEFAULT_ASSETS_DIR)
    ap.add_argument("--bundle-url", type=str, default=None, help="Commit-pinned HTTPS URL for timetable_export.json")
    ap.add_argument("--release-id", type=str, default=None, help="Target release_id for rollback mode")
    ap.add_argument("--calendar-changed", type=_parse_bool, default=True)
    ap.add_argument("--teaching-changed", type=_parse_bool, default=True)
    ap.add_argument("--database-id", type=str, default=DEFAULT_DATABASE_ID)
    ap.add_argument("--dry-run", action="store_true")
    ap.add_argument("--summary-file", type=Path, default=None)
    args = ap.parse_args(argv)

    try:
        client: FirestoreRestClient | None = None
        if not args.dry_run or args.mode == "rollback":
            sa_info = decode_service_account(os.environ.get("FIREBASE_SERVICE_ACCOUNT_BASE64"))
            client = FirestoreRestClient(sa_info, database_id=args.database_id)

        if args.mode == "publish":
            result = publish_release(
                client=client,
                assets_dir=args.assets_dir,
                bundle_url=args.bundle_url,
                calendar_changed=args.calendar_changed,
                teaching_changed=args.teaching_changed,
                dry_run=args.dry_run,
            )
        else:
            result = rollback_release(
                client=client,
                target_release_id=args.release_id,
                dry_run=args.dry_run,
            )
    except PublishError as exc:
        print(f"::error::{exc}", file=sys.stderr)
        return 1

    summary = _format_summary(result)
    print(summary)
    if args.summary_file:
        args.summary_file.parent.mkdir(parents=True, exist_ok=True)
        with args.summary_file.open("a", encoding="utf-8") as fh:
            fh.write(summary)
    return 0


if __name__ == "__main__":
    sys.exit(main())
