"""Registers a document the user is authorized to use and lists fault-code candidates in it.

Nothing is downloaded, and no meaning, pin or value is generated: every candidate is a page
reference marked NEEDS_REVIEW that a person must read in the original document.

Usage:
  python tools/knowledge_pipeline/ingest_document.py FILE --title T --document-number N \
      --revision R --i-am-authorized [--out DIR]

Text files (form feed between pages) work with the standard library; PDF needs `pypdf`.
"""
import argparse
import csv
import hashlib
import json
import re
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
DEFAULT_OUT = ROOT / "knowledge-base" / "intake"  # git-ignored: derived from the user's documents
MAX_BYTES = 300 * 1024 * 1024

# SPN/FMI pairs and MAN 5-digit codes. Part numbers such as 51.27421-0194 must not match.
SPN_FMI = re.compile(r"\bSPN\s*[:=]?\s*(\d{1,6})\s*[,/ ]*\s*FMI\s*[:=]?\s*(\d{1,2})\b", re.IGNORECASE)
MAN_CODE = re.compile(r"(?<![\w.\-])(0\d{4})(?![\w\-]|\.\d)")


def sha256_of(path):
    digest = hashlib.sha256()
    with open(path, "rb") as handle:
        for block in iter(lambda: handle.read(1 << 16), b""):
            digest.update(block)
    return digest.hexdigest()


def read_pages(path):
    if path.suffix.lower() == ".pdf":
        try:
            from pypdf import PdfReader
        except ImportError:
            raise SystemExit("PDF input needs pypdf: python -m pip install pypdf")
        reader = PdfReader(str(path))
        if reader.is_encrypted:
            raise SystemExit("encrypted PDF: protection is not bypassed")
        return [page.extract_text() or "" for page in reader.pages]
    return path.read_text(encoding="utf-8", errors="replace").split("\f")


def find_candidates(pages):
    found = []
    for number, text in enumerate(pages, start=1):
        for line in text.splitlines():
            snippet = " ".join(line.split())[:120]
            for match in SPN_FMI.finditer(line):
                found.append(("SPN_FMI", match.group(1), match.group(2), number, snippet))
            for match in MAN_CODE.finditer(line):
                found.append(("MAN_MANUFACTURER", match.group(1), "", number, snippet))
    return list(dict.fromkeys(found))


def ingest(path, title, document_number, revision, out_dir):
    path = Path(path)
    if path.stat().st_size > MAX_BYTES:
        raise SystemExit("document is larger than the intake limit")
    digest = sha256_of(path)
    pages = read_pages(path)
    candidates = find_candidates(pages)
    target = Path(out_dir) / digest[:16]
    target.mkdir(parents=True, exist_ok=True)
    record = {
        "sourceId": "SRC_USER_" + digest[:12].upper(),
        "sourceTitle": title,
        "documentNumber": document_number,
        "documentRevision": revision,
        "documentSha256": digest,
        "pageCount": len(pages),
        "pagesWithoutText": [i for i, text in enumerate(pages, 1) if not text.strip()],
        # Raised only by a person, per record, after reading the cited page.
        "verificationStatus": "UNVERIFIED",
    }
    (target / "source.json").write_text(json.dumps(record, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    with open(target / "candidates.csv", "w", encoding="utf-8", newline="") as handle:
        writer = csv.writer(handle)
        writer.writerow(["codeSystem", "code", "fmi", "page", "lineSnippet", "reviewStatus"])
        for candidate in candidates:
            snippet = candidate[4]
            if snippet.startswith(("=", "+", "-", "@")):
                snippet = "'" + snippet  # spreadsheet formula guard
            writer.writerow([*candidate[:4], snippet, "NEEDS_REVIEW"])
    return record, candidates, target


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("file")
    parser.add_argument("--title", required=True)
    parser.add_argument("--document-number", required=True)
    parser.add_argument("--revision", required=True)
    parser.add_argument("--out", default=str(DEFAULT_OUT))
    parser.add_argument("--i-am-authorized", action="store_true", help="you hold the right to process this document")
    args = parser.parse_args()
    if not args.i_am_authorized:
        raise SystemExit("refusing: pass --i-am-authorized only if you hold the right to process this document")
    record, candidates, target = ingest(args.file, args.title, args.document_number, args.revision, args.out)
    print(f"{record['pageCount']} pages, {len(candidates)} candidates, {len(record['pagesWithoutText'])} pages need OCR -> {target}")


if __name__ == "__main__":
    main()
