"""Shared helpers for the offline knowledge pipeline (runs on a workstation/CI, never inside the Android app)."""
import json
import re
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
BUNDLE = ROOT / "app/src/main/assets/knowledge-base/man_kb_bundle.json"
SAFE = {"VERIFIED_OEM", "VERIFIED_SUPPLIER"}
PAGE_RE = re.compile(r"^\d+(\s*[-–,]\s*\d+)*$")


def load_bundle(path: Path = BUNDLE) -> dict:
    return json.loads(path.read_text(encoding="utf-8"))


def is_verifiable_source(src: dict) -> bool:
    """Same rule as KnowledgeBaseValidator.isVerifiableSource: document number AND a real page number."""
    return bool(src.get("documentNumber")) and bool(src.get("pageNumber")) and bool(PAGE_RE.match(str(src["pageNumber"]).strip()))


def verifiable_ids(bundle: dict) -> set:
    return {s["sourceId"] for s in bundle.get("sources", []) if is_verifiable_source(s)}


def canonical_code(raw: str) -> str:
    up = re.sub(r"[^A-Z0-9]", "", str(raw).upper())
    if up.startswith("0X"):
        return up[2:].lstrip("0") or "0"
    if up.isdigit():
        return up.lstrip("0") or "0"
    return up
