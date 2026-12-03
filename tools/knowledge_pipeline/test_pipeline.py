import json
import tempfile
import unittest
from pathlib import Path

import sys
sys.path.insert(0, str(Path(__file__).resolve().parent))
import build_knowledge_pack  # noqa: E402
import generate_reports  # noqa: E402
import ingest_document  # noqa: E402
from validate_provenance import find_unjustified_claims, is_verifiable  # noqa: E402


class PipelineTest(unittest.TestCase):
    def test_source_without_page_or_document_proof_is_not_verifiable(self):
        source = {"documentNumber": "D", "documentRevision": "1", "pageNumber": "12", "sourceUrl": "https://example.com/"}
        self.assertFalse(is_verifiable(source))
        self.assertTrue(is_verifiable({**source, "documentSha256": "a" * 64}))
        self.assertFalse(is_verifiable({**source, "documentSha256": "a" * 64, "pageNumber": "Portal Index"}))

    def test_strong_claim_without_backing_is_reported(self):
        data = {"sources": [], "faultCodes": [{"id": "x", "verificationStatus": "VERIFIED_OEM", "sourceRefs": []}]}
        self.assertEqual(1, len(find_unjustified_claims(data)))

    def test_committed_bundle_matches_sources(self):
        _, text = build_knowledge_pack.build()
        self.assertEqual(build_knowledge_pack.BUNDLE.read_text(encoding="utf-8"), text)

    def test_ingest_lists_candidates_for_review_and_ignores_part_numbers(self):
        with tempfile.TemporaryDirectory() as folder:
            document = Path(folder) / "doc.txt"
            document.write_text("Part 51.27421-0194\fCode 03776 shown\nSPN 157 FMI 18", encoding="utf-8")
            record, candidates, target = ingest_document.ingest(document, "T", "N", "R", folder)
            self.assertEqual("UNVERIFIED", record["verificationStatus"])
            self.assertEqual({("MAN_MANUFACTURER", "03776", ""), ("SPN_FMI", "157", "18")}, {c[:3] for c in candidates})
            self.assertTrue(all(c[3] == 2 for c in candidates))
            self.assertIn("NEEDS_REVIEW", (target / "candidates.csv").read_text(encoding="utf-8"))
            self.assertEqual(record, json.loads((target / "source.json").read_text(encoding="utf-8")))

    def test_conflicting_pin_functions_are_detected(self):
        data = {"connectors": [{"id": "c", "pins": [{"pinNumber": "1", "functionEn": "A"}, {"pinNumber": "1", "functionEn": "B"}]}]}
        self.assertEqual("PIN", generate_reports.find_conflicts(data)[0][0])


if __name__ == "__main__":
    unittest.main()
