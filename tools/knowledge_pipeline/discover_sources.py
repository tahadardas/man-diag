#!/usr/bin/env python3
"""Writes the mandatory MAN source list (docs/MISSING_SOURCES.md input) into source_registry.json with access=not_accessed.
Run with --probe to test reachability (HTTP HEAD). Reachability is NOT the same as permission to extract."""
import json
import sys
import urllib.request
from common import ROOT

SOURCES = [
    ("SRC_MAN_SD812A", "MAN SD 812a en (2006) Fault Messages", "https://www.truckspares365.co.uk/hub/wp-content/uploads/2022/08/MAN-Fault-Messages-PDF-Manual.pdf", "81.99596-4772", "2006", 203),
    ("SRC_MAN_SD812C", "MAN SD 812c en-online (04.2013)", "https://pdfcoffee.com/2013-fault-codes-pdf-free.html", None, "04.2013", 286),
    ("SRC_MAN_T18_EDC7", "MAN T18 EDC7 Common Rail", "https://pdfcoffee.com/man-t18-edc7-comon-rail-81992986842-eng-pdf-pdf-free.html", "81.99298-6842", "6", None),
    ("SRC_MAN_EDC17", "MAN EDC17 training", "https://www.scribd.com/document/811895942/MAN-EDC17", None, None, None),
    ("SRC_MAN_FFR_LIST", "MAN FFR fault codes list", "https://truckmanualshub.com/man-ffr-fault-codes-list/", None, None, None),
    ("SRC_MAN_ZBR_LIST", "MAN ZBR fault codes", "https://www.truck-manuals.net/man-fault-codes/man-fault-codes-zbr/", None, None, None),
    ("SRC_MAN_RMI", "MAN public RMI portal", "https://public.man.eu/portal/asp/en", None, None, None),
]


def main() -> None:
    reg_path = ROOT / "knowledge-base/sources/source_registry.json"
    reg = json.loads(reg_path.read_text(encoding="utf-8")) if reg_path.exists() else {}
    for sid, title, url, doc, rev, pages in SOURCES:
        e = reg.setdefault(sid, {"title": title, "url": url, "documentNumber": doc, "revision": rev, "totalPages": pages,
                                 "license": "unknown", "access": "not_accessed", "notes": ""})
        if "--probe" in sys.argv:
            try:
                req = urllib.request.Request(url, method="HEAD", headers={"User-Agent": "kb-pipeline"})
                with urllib.request.urlopen(req, timeout=15) as r:
                    e["notes"] = f"reachable HTTP {r.status} (probe only; not extracted)"
            except Exception as ex:  # noqa: BLE001
                e["notes"] = f"unreachable: {ex}"
    reg_path.parent.mkdir(parents=True, exist_ok=True)
    reg_path.write_text(json.dumps(reg, ensure_ascii=False, indent=2), encoding="utf-8")
    print(f"{len(SOURCES)} sources registered as not_accessed")


if __name__ == "__main__":
    main()
