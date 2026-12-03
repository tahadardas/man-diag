#!/usr/bin/env python3
"""Registers/updates a technical source in knowledge-base/sources/source_registry.json.
Usage: register_source.py --id SRC_X --title T --url U [--doc NUM] [--revision R] [--pages N] --license {licensed,user-supplied,unknown,restricted}
                          --access {accessed,not_accessed,login_required}
Nothing is downloaded here. A source is only 'accessed' if a person or an authorised tool actually read it."""
import argparse
import json
from common import ROOT

REG = ROOT / "knowledge-base/sources/source_registry.json"


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("--id", required=True); ap.add_argument("--title", required=True); ap.add_argument("--url", default=None)
    ap.add_argument("--doc", default=None); ap.add_argument("--revision", default=None); ap.add_argument("--pages", type=int, default=None)
    ap.add_argument("--license", choices=["licensed", "user-supplied", "unknown", "restricted"], default="unknown")
    ap.add_argument("--access", choices=["accessed", "not_accessed", "login_required"], default="not_accessed")
    ap.add_argument("--notes", default="")
    a = ap.parse_args()
    reg = json.loads(REG.read_text(encoding="utf-8")) if REG.exists() else {}
    reg[a.id] = {"title": a.title, "url": a.url, "documentNumber": a.doc, "revision": a.revision, "totalPages": a.pages,
                 "license": a.license, "access": a.access, "notes": a.notes}
    REG.parent.mkdir(parents=True, exist_ok=True)
    REG.write_text(json.dumps(reg, ensure_ascii=False, indent=2), encoding="utf-8")
    print(f"registered {a.id} ({a.access}, license={a.license})")


if __name__ == "__main__":
    main()
