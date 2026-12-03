#!/usr/bin/env python3
"""Normalises extracted DTC rows into FaultCodeEntry JSON for a Knowledge Pack.
Input : JSON lines with {module, variant?, code, fmi?, title, source_id, page, [system]}   (from extract_pdf_tables.py or manual entry)
Output: list of FaultCodeEntry dicts, always verificationStatus=UNVERIFIED, coverageStatus=CODE_DEFINITION_ONLY.
Rows without a source_id AND a numeric page are rejected (never invented). Duplicate (module,variant,code,fmi) rows are kept once
and conflicting titles are reported instead of overwritten."""
import json
import sys
from common import canonical_code, PAGE_RE


def normalise(rows):
    out, rejected, conflicts, seen = [], [], [], {}
    for i, r in enumerate(rows):
        miss = [k for k in ("module", "code", "title", "source_id", "page") if not str(r.get(k, "")).strip()]
        if miss or not PAGE_RE.match(str(r["page"]).strip()):
            rejected.append({"row": i, "reason": f"missing/invalid {miss or ['page']}", "data": r})
            continue
        fmi = r.get("fmi")
        if fmi not in (None, "") and not (0 <= int(fmi) <= 31):
            rejected.append({"row": i, "reason": "FMI out of range", "data": r})
            continue
        fmi = None if fmi in (None, "") else int(fmi)
        mod = r["module"].upper()
        variant = (r.get("variant") or mod).upper()
        key = (variant, r.get("system", "MAN_MANUFACTURER"), canonical_code(r["code"]), fmi)
        if key in seen:
            if seen[key]["titleEn"] != r["title"]:
                conflicts.append({"key": key, "first": seen[key]["titleEn"], "second": r["title"], "page": r["page"]})
            continue
        entry = {
            "id": f"fc_{variant.lower()}_{canonical_code(r['code'])}_{fmi if fmi is not None else 'x'}",
            "key": {"manufacturer": "MAN", "vehicleGeneration": r.get("generation", "ALL"), "engineVariant": r.get("engine", "ALL"),
                    "moduleVariant": variant, "codeSystem": r.get("system", "MAN_MANUFACTURER"), "code": str(r["code"]), "fmi": fmi,
                    "softwareApplicability": "ALL"},
            "issuingModuleCode": mod, "titleAr": r.get("title_ar", r["title"]), "titleEn": r["title"], "descriptionAr": r.get("description_ar", r["title"]),
            "fmiNotesAr": None, "severity": "MEDIUM", "symptomsAr": [], "possibleCausesAr": [], "relatedSensorIds": [],
            "relatedComponentNamesAr": [], "relatedDiagramIds": [], "diagnosticStepsAr": [], "expectedValuesAr": [], "possibleRepairsAr": [],
            "postRepairVerificationAr": [], "relatedFaultCodes": [], "sourceRefs": [r["source_id"]], "verificationStatus": "UNVERIFIED",
            "coverageStatus": "CODE_DEFINITION_ONLY",
            "fieldSources": {"title": {"sourceRefs": [r["source_id"]], "verificationStatus": "UNVERIFIED"}},
        }
        seen[key] = entry
        out.append(entry)
    return out, rejected, conflicts


if __name__ == "__main__":
    rows = [json.loads(l) for l in open(sys.argv[1], encoding="utf-8") if l.strip()]
    entries, rejected, conflicts = normalise(rows)
    json.dump({"faults": entries, "rejected": rejected, "conflicts": conflicts}, open(sys.argv[2], "w", encoding="utf-8"), ensure_ascii=False, indent=2)
    print(f"accepted={len(entries)} rejected={len(rejected)} conflicts={len(conflicts)}")
