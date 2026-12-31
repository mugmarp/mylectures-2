from __future__ import annotations

import base64
import hashlib
import json
import sys
import tempfile
import threading
import unittest
from http.server import BaseHTTPRequestHandler, HTTPServer
from pathlib import Path
from typing import Any

TOOLS_DIR = Path(__file__).resolve().parent.parent
if str(TOOLS_DIR) not in sys.path:
    sys.path.insert(0, str(TOOLS_DIR))

import publish_firestore_timetable as pub  # noqa: E402
import sync_must_portal as sync  # noqa: E402


class FakeFirestoreClient:
    def __init__(self, initial: dict[str, dict[str, Any]] | None = None) -> None:
        self.docs: dict[str, dict[str, Any]] = dict(initial or {})
        self.writes: list[tuple[str, dict[str, Any]]] = []

    def get_document(self, doc_path: str) -> dict[str, Any] | None:
        val = self.docs.get(doc_path.strip("/"))
        return dict(val) if val is not None else None

    def set_document(self, doc_path: str, data: dict[str, Any]) -> None:
        key = doc_path.strip("/")
        copy = json.loads(json.dumps(data))
        self.docs[key] = copy
        self.writes.append((key, copy))


def _write_valid_assets(assets_dir: Path, include_hashes: bool = True, draft_number: int = 2) -> tuple[str, str]:
    calendar = {
        "academic_year": "2026/2027",
        "semesters": [
            {
                "number": 1,
                "name": "Semester 1",
                "start_date": "2026-08-17",
                "end_date": "2026-12-18",
                "exam_status": "NOT_PUBLISHED",
            }
        ],
        "milestones": [
            {
                "id": "sem1_teaching",
                "title": "Teaching",
                "phase": "TEACHING",
                "start_date": "2026-08-24",
                "end_date": "2026-11-27",
            }
        ],
        "last_updated": 1798000000000,
    }
    entries = [
        {
            "natural_key": "BCS1_Mon_0800_CSC1101",
            "program_group": "BCS 1",
            "day": "Monday",
            "time_slot": "08:00 - 10:00",
            "start_time": "08:00",
            "end_time": "10:00",
            "course_code": "CSC1101",
            "course_title": "Programming",
            "session_type": "Lecture",
            "lecturer": "Dr. A",
            "room": "LT1",
            "shared_with": [],
            "floor": 1,
        }
    ]
    export_text = sync.serialize_json_payload(entries)
    bundle_sha = f"sha256:{hashlib.sha256(export_text.encode('utf-8')).hexdigest()}"
    content_hash = sync.compute_entries_hash(entries)
    meta: dict[str, Any] = {
        "schema_version": 1,
        "version_label": f"Draft {draft_number}",
        "status": "Draft",
        "is_final": False,
        "draft_number": draft_number,
        "academic_year": "2026/2027",
        "semester": "Semester 1",
        "release_notes": f"Draft {draft_number} notes",
        "source": "MUST Academic Registrar",
        "total_sessions": len(entries),
        "last_updated": 1798000001000,
    }
    if include_hashes:
        meta["content_hash"] = content_hash
        meta["bundle_sha256"] = bundle_sha
        meta["release_id"] = sync.build_release_id(meta, content_hash)

    (assets_dir / "academic_calendar.json").write_text(sync.serialize_json_payload(calendar), encoding="utf-8")
    (assets_dir / "timetable_export.json").write_text(export_text, encoding="utf-8")
    (assets_dir / "timetable_metadata.json").write_text(sync.serialize_json_payload(meta), encoding="utf-8")
    return bundle_sha, export_text


class _StaticHandler(BaseHTTPRequestHandler):
    payload: bytes = b""

    def do_GET(self) -> None:  # noqa: N802
        self.send_response(200)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(self.payload)))
        self.end_headers()
        self.wfile.write(self.payload)

    def log_message(self, format: str, *args: Any) -> None:  # noqa: A002
        return


class PublishFirestoreTimetableTest(unittest.TestCase):
    def test_firestore_value_round_trip(self) -> None:
        source = {
            "none_val": None,
            "bool_true": True,
            "bool_false": False,
            "int_val": 1304,
            "float_val": 3.5,
            "str_val": "Draft 2",
            "list_val": [1, "two", {"nested": True}],
            "map_val": {"a": "b", "c": 42},
        }
        encoded = pub.dict_to_firestore_fields(source)
        # Ensure bools encode as booleanValue rather than integerValue.
        self.assertIn("booleanValue", encoded["bool_true"])
        self.assertIn("integerValue", encoded["int_val"])
        decoded = pub.firestore_fields_to_dict(encoded)
        self.assertEqual(source, decoded)

    def test_decode_service_account_rejects_bad_input_without_leaking_secret(self) -> None:
        secret_marker = "super-secret-value-123"
        with self.assertRaises(pub.PublishError) as ctx:
            pub.decode_service_account(secret_marker)
        self.assertNotIn(secret_marker, str(ctx.exception))

        with self.assertRaises(pub.PublishError):
            pub.decode_service_account("")

        valid_payload = base64.b64encode(
            json.dumps(
                {
                    "project_id": "mustttdb",
                    "private_key": "placeholder-key",
                    "client_email": "bot@example.iam.gserviceaccount.com",
                }
            ).encode("utf-8")
        ).decode("ascii")
        decoded = pub.decode_service_account(valid_payload)
        self.assertEqual(decoded["project_id"], "mustttdb")

    def test_verify_bundle_url_sha256_localhost_match_and_mismatch(self) -> None:
        payload = b'[{"natural_key":"k1"}]\n'
        expected = f"sha256:{hashlib.sha256(payload).hexdigest()}"

        handler_cls = type("BoundHandler", (_StaticHandler,), {"payload": payload})
        server = HTTPServer(("127.0.0.1", 0), handler_cls)
        thread = threading.Thread(target=server.serve_forever, daemon=True)
        thread.start()
        try:
            url = f"http://127.0.0.1:{server.server_port}/timetable_export.json"
            actual = pub.verify_bundle_url_sha256(url, expected, retries=1, backoff_seconds=0)
            self.assertEqual(actual, expected)

            with self.assertRaises(pub.PublishError):
                pub.verify_bundle_url_sha256(url, "sha256:0000", retries=1, backoff_seconds=0)
        finally:
            server.shutdown()
            server.server_close()

        with self.assertRaises(pub.PublishError):
            pub.verify_bundle_url_sha256("http://example.com/timetable_export.json", expected, retries=1)

    def test_publish_writes_calendar_first_archives_previous_and_writes_metadata_last(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            assets_dir = Path(tmp)
            bundle_sha, _ = _write_valid_assets(assets_dir, include_hashes=True, draft_number=2)
            old_meta = {
                "release_id": "2026-2027_semester1_draft1_aaaaaaaaaa",
                "version_label": "Draft 1",
                "is_final": False,
                "academic_year": "2026/2027",
                "semester": "Semester 1",
                "bundle_sha256": "sha256:old",
                "bundle_url": "https://raw.githubusercontent.com/mugmarp/mylectures-2/oldsha/app/src/main/assets/timetable_export.json",
                "last_updated": 1797000000000,
            }
            client = FakeFirestoreClient({"timetable/metadata": old_meta})
            verified: list[tuple[str, str]] = []

            def fake_verify(url: str, sha: str) -> str:
                verified.append((url, sha))
                return sha

            bundle_url = "https://raw.githubusercontent.com/mugmarp/mylectures-2/newsha/app/src/main/assets/timetable_export.json"
            result = pub.publish_release(
                client=client,
                assets_dir=assets_dir,
                bundle_url=bundle_url,
                calendar_changed=True,
                teaching_changed=True,
                verify_fn=fake_verify,
                now_ms=1798000005000,
            )

            self.assertEqual(verified, [(bundle_url, bundle_sha)])
            write_paths = [p for p, _ in client.writes]
            self.assertEqual(write_paths[0], "timetable/calendar")
            self.assertEqual(write_paths[-1], "timetable/metadata")
            self.assertIn("timetable_releases/previous", write_paths)
            self.assertIn("timetable_releases/2026-2027_semester1_draft1_aaaaaaaaaa", write_paths)
            self.assertEqual(client.docs["timetable/metadata"]["previous_release_id"], old_meta["release_id"])
            self.assertEqual(client.docs["timetable/metadata"]["bundle_url"], bundle_url)
            self.assertEqual(result["previous_release_id"], old_meta["release_id"])

    def test_publish_aborts_before_any_write_on_bundle_verification_failure(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            assets_dir = Path(tmp)
            _write_valid_assets(assets_dir, include_hashes=True, draft_number=2)
            client = FakeFirestoreClient()

            def failing_verify(url: str, sha: str) -> str:
                raise pub.PublishError("mismatch")

            with self.assertRaises(pub.PublishError):
                pub.publish_release(
                    client=client,
                    assets_dir=assets_dir,
                    bundle_url="https://raw.githubusercontent.com/mugmarp/mylectures-2/badsha/app/src/main/assets/timetable_export.json",
                    calendar_changed=True,
                    teaching_changed=True,
                    verify_fn=failing_verify,
                )
            self.assertEqual(client.writes, [])

    def test_publish_computes_hashes_for_legacy_metadata_without_hash_fields(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            assets_dir = Path(tmp)
            bundle_sha, _ = _write_valid_assets(assets_dir, include_hashes=False, draft_number=2)
            client = FakeFirestoreClient()
            result = pub.publish_release(
                client=client,
                assets_dir=assets_dir,
                bundle_url=None,
                calendar_changed=False,
                teaching_changed=True,
            )
            self.assertTrue(result["metadata_published"])
            self.assertEqual(client.docs["timetable/metadata"]["bundle_sha256"], bundle_sha)
            self.assertTrue(client.docs["timetable/metadata"]["release_id"].startswith("2026-2027_semester1_draft2_"))

    def test_publish_dry_run_performs_zero_writes(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            assets_dir = Path(tmp)
            _write_valid_assets(assets_dir, include_hashes=True, draft_number=2)
            client = FakeFirestoreClient()
            result = pub.publish_release(
                client=client,
                assets_dir=assets_dir,
                bundle_url="https://raw.githubusercontent.com/mugmarp/mylectures-2/sha/app/src/main/assets/timetable_export.json",
                dry_run=True,
            )
            self.assertTrue(result["dry_run"])
            self.assertEqual(client.writes, [])

    def test_publish_same_release_preserves_previous_release_id(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            assets_dir = Path(tmp)
            _write_valid_assets(assets_dir, include_hashes=True, draft_number=2)
            local_meta = json.loads((assets_dir / "timetable_metadata.json").read_text(encoding="utf-8"))
            same_id = local_meta["release_id"]
            existing_meta = {
                "release_id": same_id,
                "previous_release_id": "2026-2027_semester1_draft1_aaaaaaaaaa",
                "last_updated": 1797000000000,
            }
            client = FakeFirestoreClient(
                {
                    "timetable/metadata": existing_meta,
                    "timetable_releases/previous": {"release_id": "2026-2027_semester1_draft1_aaaaaaaaaa"},
                }
            )
            result = pub.publish_release(
                client=client,
                assets_dir=assets_dir,
                bundle_url="https://raw.githubusercontent.com/mugmarp/mylectures-2/sha/app/src/main/assets/timetable_export.json",
                calendar_changed=False,
                teaching_changed=True,
                verify_fn=lambda url, sha: sha,
            )
            self.assertEqual(
                client.docs["timetable/metadata"]["previous_release_id"],
                "2026-2027_semester1_draft1_aaaaaaaaaa",
            )
            self.assertEqual(
                client.docs["timetable_releases/previous"]["release_id"],
                "2026-2027_semester1_draft1_aaaaaaaaaa",
            )
            self.assertEqual(result["previous_release_id"], "2026-2027_semester1_draft1_aaaaaaaaaa")

    def test_rollback_restores_previous_and_saves_current_for_reversibility(self) -> None:
        current = {
            "release_id": "2026-2027_semester1_draft3_3333333333",
            "version_label": "Draft 3",
            "is_final": False,
            "academic_year": "2026/2027",
            "semester": "Semester 1",
            "bundle_url": "https://raw.githubusercontent.com/mugmarp/mylectures-2/sha3/app/src/main/assets/timetable_export.json",
            "bundle_sha256": "sha256:3333",
            "last_updated": 2000,
        }
        previous = {
            "release_id": "2026-2027_semester1_draft2_2222222222",
            "version_label": "Draft 2",
            "is_final": False,
            "academic_year": "2026/2027",
            "semester": "Semester 1",
            "bundle_url": "https://raw.githubusercontent.com/mugmarp/mylectures-2/sha2/app/src/main/assets/timetable_export.json",
            "bundle_sha256": "sha256:2222",
            "last_updated": 1000,
            "archived_at": 1500,
        }
        client = FakeFirestoreClient(
            {
                "timetable/metadata": current,
                "timetable_releases/previous": previous,
            }
        )
        result = pub.rollback_release(
            client=client,
            verify_fn=lambda url, sha: sha,
            now_ms=1800,
        )
        self.assertEqual(result["restored_release_id"], previous["release_id"])
        self.assertEqual(client.docs["timetable/metadata"]["release_id"], previous["release_id"])
        self.assertEqual(client.docs["timetable/metadata"]["last_updated"], 2001)
        self.assertNotIn("archived_at", client.docs["timetable/metadata"])
        self.assertEqual(client.docs["timetable_releases/previous"]["release_id"], current["release_id"])

    def test_rollback_warns_on_same_term_final_to_draft(self) -> None:
        current = {
            "release_id": "2026-2027_semester1_final_9999999999",
            "version_label": "Final Timetable",
            "is_final": True,
            "academic_year": "2026/2027",
            "semester": "Semester 1",
            "last_updated": 5000,
        }
        previous = {
            "release_id": "2026-2027_semester1_draft2_2222222222",
            "version_label": "Draft 2",
            "is_final": False,
            "academic_year": "2026/2027",
            "semester": "Semester 1",
            "last_updated": 4000,
        }
        client = FakeFirestoreClient(
            {
                "timetable/metadata": current,
                "timetable_releases/previous": previous,
            }
        )
        result = pub.rollback_release(client=client, dry_run=True)
        self.assertTrue(any("FINAL -> DRAFT" in n for n in result["notes"]))
        self.assertEqual(client.writes, [])


if __name__ == "__main__":
    unittest.main()
