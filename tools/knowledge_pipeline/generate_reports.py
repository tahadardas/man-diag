"""Generates coverage and conflict reports from the split knowledge-base files.

Usage:  python tools/knowledge_pipeline/generate_reports.py
Every number is counted from the data; nothing is estimated.
"""
import json
import sys
from collections import Counter, defaultdict
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from build_knowledge_pack import KB, ROOT, SECTIONS  # noqa: E402
from validate_provenance import STRONG, is_verifiable  # noqa: E402

DOCS = ROOT / "docs"
HEADER = "> مولّد آلياً بواسطة `tools/knowledge_pipeline/generate_reports.py`. لا تعدله يدوياً.\n"


def load():
    return {name: json.loads((KB / rel).read_text(encoding="utf-8")) for name, rel in SECTIONS.items()}


def table(headers, rows):
    lines = ["| " + " | ".join(headers) + " |", "|" + "---|" * len(headers)]
    lines += ["| " + " | ".join(str(cell).replace("|", "/") for cell in row) + " |" for row in rows]
    return "\n".join(lines) + "\n"


def by_status(items, group):
    groups = defaultdict(Counter)
    for item in items:
        groups[group(item)][item.get("verificationStatus", "UNVERIFIED")] += 1
    statuses = sorted({status for counter in groups.values() for status in counter})
    rows = [[name, sum(c.values()), sum(c[s] for s in STRONG), *[c[s] for s in statuses]] for name, c in sorted(groups.items())]
    total = Counter()
    for counter in groups.values():
        total.update(counter)
    rows.append(["**الإجمالي**", sum(total.values()), sum(total[s] for s in STRONG), *[total[s] for s in statuses]])
    return table(["المجموعة", "السجلات", "معتمد (OEM/مورد)", *statuses], rows)


def find_conflicts(data):
    conflicts = []
    pins = defaultdict(set)
    for connector in data.get("connectors", []):
        for pin in connector.get("pins", []):
            pins[(connector["id"], pin["pinNumber"])].add(pin.get("functionEn", ""))
    for (connector, number), functions in pins.items():
        if len(functions) > 1:
            conflicts.append(("PIN", f"{connector}:{number}", " ⟷ ".join(sorted(functions))))
    faults = defaultdict(set)
    for fault in data.get("faultCodes", []):
        key = fault["key"]
        identity = "/".join(str(key.get(f)) for f in
                            ("codeSystem", "code", "fmi", "moduleVariant", "engineVariant", "vehicleGeneration", "softwareApplicability"))
        faults[identity].add(fault.get("titleEn", ""))
    for identity, titles in faults.items():
        if len(titles) > 1:
            conflicts.append(("FAULT", identity, " ⟷ ".join(sorted(titles))))
    return conflicts


def build_reports(data):
    pins = [pin for connector in data["connectors"] for pin in connector["pins"]]
    sources = data["sources"]
    verifiable = [s for s in sources if is_verifiable(s)]
    reports = {}
    reports["DTC_COVERAGE_BY_MODULE.md"] = "# تغطية الأكواد حسب الوحدة\n\n" + HEADER + "\n" + by_status(
        data["faultCodes"], lambda f: f.get("issuingModuleCode") or f["key"].get("moduleVariant", "?"))
    reports["PINOUT_COVERAGE_REPORT.md"] = "# تغطية الأطراف (Pinouts)\n\n" + HEADER + "\n" + by_status(
        pins, lambda p: p["connectorId"])
    reports["SENSOR_COVERAGE_REPORT.md"] = "# تغطية الحساسات\n\n" + HEADER + "\n" + by_status(
        data["sensors"], lambda s: s.get("categoryAr", "?"))
    reports["SOURCE_COVERAGE_REPORT.md"] = (
        "# تغطية المصادر\n\n" + HEADER +
        f"\nمصادر مسجلة: {len(sources)} — مصادر قابلة للتحقق (رقم ومراجعة وصفحة وبصمة/رابط محدد): {len(verifiable)}.\n\n" +
        table(["المصدر", "الحالة", "رقم الوثيقة", "المراجعة", "الصفحة", "قابل للتحقق"],
              [[s["sourceId"], s.get("verificationStatus", ""), s.get("documentNumber") or "—",
                s.get("documentRevision") or "—", s.get("pageNumber") or "—", "نعم" if is_verifiable(s) else "لا"]
               for s in sources]))
    conflicts = find_conflicts(data)
    reports["DATA_CONFLICTS.md"] = "# تعارضات البيانات\n\n" + HEADER + "\n" + (
        table(["النوع", "المعرف", "القيم المتعارضة"], conflicts) if conflicts else
        "لم يكشف الفحص الآلي تعارضاً (نفس الطرف بوظيفتين، أو نفس مفتاح العطل بعنوانين). "
        "هذا لا يثبت صحة البيانات.\n")
    return reports


def main():
    DOCS.mkdir(exist_ok=True)
    for name, text in build_reports(load()).items():
        (DOCS / name).write_text(text, encoding="utf-8", newline="\n")
        print("wrote", name)


if __name__ == "__main__":
    main()
