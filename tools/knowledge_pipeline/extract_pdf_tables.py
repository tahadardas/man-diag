#!/usr/bin/env python3
"""Extracts raw table rows (with page numbers) from a LOCAL, lawfully obtained PDF (user-supplied catalogue).
Requires pdfplumber (MIT). No network access, no login bypass. Output: JSON lines {page, cells:[...]} and a coverage report
(pages processed / pages with tables / pages without text -> candidates for OCR). Parsing into DTC rows is source-specific."""
import json
import sys

try:
    import pdfplumber
except ImportError:  # pragma: no cover
    sys.exit("pdfplumber is required: pip install pdfplumber")


def main(pdf_path: str, out_path: str) -> None:
    total = with_tables = no_text = rows = 0
    with pdfplumber.open(pdf_path) as pdf, open(out_path, "w", encoding="utf-8") as out:
        for i, page in enumerate(pdf.pages, start=1):
            total += 1
            if not (page.extract_text() or "").strip():
                no_text += 1
                out.write(json.dumps({"page": i, "needs_ocr": True}) + "\n")
                continue
            tables = page.extract_tables()
            if tables:
                with_tables += 1
            for t in tables:
                for row in t:
                    rows += 1
                    out.write(json.dumps({"page": i, "cells": [c if c is None else " ".join(str(c).split()) for c in row]}, ensure_ascii=False) + "\n")
    print(json.dumps({"pdf": pdf_path, "pages": total, "pagesWithTables": with_tables, "pagesWithoutText(needOcr)": no_text, "rows": rows}, indent=2))


if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2])
