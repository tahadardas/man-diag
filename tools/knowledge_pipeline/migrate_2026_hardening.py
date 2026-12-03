"""One-time, idempotent data migration applied to the split knowledge-base JSON.

1. Removes OEM / supplier verification claims that cite no checkable source (document + revision + page + file).
2. Replaces the mixed-unit definitions of 03063 / 03200 / 03201 by one record per unit.
3. Removes unsupported assumptions from EDC 03779 and adds EDC 03929.

The corrected wording comes from the project owner's citation of the documents; the documents
themselves were not obtained, so every such record is UNVERIFIED until checked against them.
"""
import copy
import json
from pathlib import Path

KB = Path(__file__).resolve().parents[2] / "knowledge-base"
STRONG = {"VERIFIED_OEM", "VERIFIED_SUPPLIER"}
NOTE = "منقول عن إفادة مالك المشروع استناداً إلى المرجع المذكور؛ لم تتم مطابقته مع الوثيقة الأصلية بعد."


def load(rel):
    return json.loads((KB / rel).read_text(encoding="utf-8"))


def save(rel, data):
    (KB / rel).write_text(json.dumps(data, ensure_ascii=False, indent=2) + "\n", encoding="utf-8", newline="\n")


def downgrade(record):
    changed = 0
    if isinstance(record, dict):
        if record.get("verificationStatus") in STRONG | {"VERIFIED_WORKSHOP"}:
            record["verificationStatus"] = "REFERENCE_ONLY"
            changed += 1
        for value in record.values():
            changed += downgrade(value)
    elif isinstance(record, list):
        for value in record:
            changed += downgrade(value)
    return changed


def reported_source(source_id, title, number, revision, page):
    return {
        "sourceId": source_id, "sourceTitle": title, "sourceUrl": None,
        "documentNumber": number, "documentRevision": revision, "pageNumber": page,
        "manufacturer": "MAN Truck & Bus", "verificationStatus": "UNVERIFIED",
        "applicableVehicleIds": [], "applicableEngineIds": [], "applicableModuleIds": [],
        "verificationDate": None,
    }


def fault(template, module, code, title_ar, title_en, source, page, generation="ALL", engine="ALL",
          severity="MEDIUM", monitoring=None):
    f = copy.deepcopy(template)
    for key, value in f.items():
        if isinstance(value, list):
            f[key] = []
    f.update({
        "id": f"fc_{module.lower()}_{code}",
        "key": {
            "manufacturer": "MAN", "vehicleGeneration": generation, "engineVariant": engine,
            "moduleVariant": module, "codeSystem": "MAN_MANUFACTURER", "code": code, "fmi": None,
            "softwareApplicability": "ALL",
        },
        "issuingModuleCode": module, "titleAr": title_ar, "titleEn": title_en,
        "descriptionAr": f"{title_ar}. {NOTE}", "fmiNotesAr": None, "severity": severity,
        "sharedCircuitTag": None, "diagnosticTreeId": None, "sourceRefs": [source],
        "verificationStatus": "UNVERIFIED", "coverageStatus": "CODE_DEFINITION_ONLY",
        "monitoringStrategyAr": monitoring,
        "fieldProvenance": {"title": {"sourceId": source, "sourcePage": page, "verificationStatus": "UNVERIFIED"}},
    })
    return f


def main():
    files = [
        "sources/sources.json", "trucks/trucks.json", "engines/engines.json", "sensors/sensors.json", "control_units/control_units.json",
        "connectors/connectors.json", "fault_codes/fault_codes.json", "diagnostic_rules/rules.json",
        "diagnostic_trees/trees.json", "symptoms/symptoms.json", "wiring/diagrams.json",
        "measurement_specs/specs.json",
    ]
    data = {rel: load(rel) for rel in files}
    downgraded = sum(downgrade(d) for d in data.values())

    sources = data["sources/sources.json"]
    known = {s["sourceId"] for s in sources}
    for src in [
        reported_source("SRC_MAN_SD812A_2006", "MAN SD 812a en - Fault messages (2006)", "81.99596-4772", "SD 812a 2006", "41, 63"),
        reported_source("SRC_MAN_T18_EDC7", "MAN T18 EDC7 Common Rail", "81.99298-6842", "6th edition", "305, 358"),
    ]:
        if src["sourceId"] not in known:
            sources.append(src)

    faults = data["fault_codes/fault_codes.json"]
    by_id = {f["id"]: f for f in faults}
    template = faults[0]
    sd, t18 = "SRC_MAN_SD812A_2006", "SRC_MAN_T18_EDC7"
    replaced = {"fc_ffr_03063", "fc_ebs_03200", "fc_edc_03063", "fc_ecas_03063"}
    new = [
        fault(template, "EDC", "03063", "عدم اكتمال مرحلة التشغيل اللاحق (After-run)", "After-run phase not completed", sd, "41"),
        fault(template, "FFR", "03063", "تجاوز زمن استقبال رسالة EDC2", "EDC2 message receive timeout", sd, "41"),
        fault(template, "ECAS", "03063", "خلل يتعلق برسالة EEC1", "EEC1 message fault", sd, "41"),
        fault(template, "ECAS", "03200", "تغذية أو تغذية راجعة لصمامات النظام", "System valve supply / feedback", sd, "63"),
        fault(template, "FFR", "03200", "رسالة ETC1 — البايت الرابع", "ETC1 message, byte 4", sd, "63"),
        fault(template, "EBS", "03200", "سجل يتعلق بوحدة تنظيم ضغط المحور الخلفي الأيسر", "Rear axle left pressure control module", sd, "63", severity="HIGH"),
        fault(template, "ZBR2", "03201", "مراقبة انخفاض ضغط الهواء عند الفلتر", "Low air pressure at filter monitoring", sd, "63"),
        fault(template, "EBS", "03201", "خلل دائرة حساس عجلة مرتبط بوحدة ضغط المحور الخلفي الأيسر", "Wheel sensor circuit, rear left pressure module", sd, "63", severity="HIGH"),
        fault(template, "ECAS", "03201", "صمام التعليق الخلفي الأيسر", "Rear left suspension valve", sd, "63"),
        fault(template, "FFR", "03201", "رسالة ETC1 — البايتان الخامس والسادس", "ETC1 message, bytes 5 and 6", sd, "63"),
        fault(template, "EHLA", "03201", "مخرج صمام", "Valve output", sd, "63"),
        fault(template, "OBDU", "03201", "ضغط الشحن", "Boost pressure", sd, "63"),
        fault(template, "EDC", "03929", "مراقبة EGR بواسطة حساس Lambda", "EGR monitoring by lambda", t18, "358",
              engine="D2066/D2676", monitoring="مراقبة EGR بواسطة Lambda. ظهور الكود لا يعني بالضرورة تقييد العزم."),
    ]
    new_ids = {f["id"] for f in new}
    faults = [f for f in faults if f["id"] not in replaced | new_ids]

    leak = by_id["fc_edc_03779"]
    leak["key"]["fmi"] = None
    leak["monitoringStrategyAr"] = "مراقبة تسريب دائرة الضغط العالي عبر تعويض كمية الوقود."
    leak["sourceRefs"] = sorted(set(leak["sourceRefs"]) | {t18})
    leak["fieldProvenance"] = {"monitoringStrategy": {"sourceId": t18, "sourcePage": "305", "verificationStatus": "UNVERIFIED"}}

    data["fault_codes/fault_codes.json"] = faults + new

    # This rule treated 03063 / 03200 as one CAN symptom although their meaning depends on the unit.
    rules = [r for r in data["diagnostic_rules/rules.json"] if r["ruleId"] != "RULE_TCAN_BACKBONE"]
    data["diagnostic_rules/rules.json"] = rules

    for rel, d in data.items():
        save(rel, d)
    print(f"downgraded claims: {downgraded}; fault records: {len(data['fault_codes/fault_codes.json'])}; rules: {len(rules)}")


if __name__ == "__main__":
    main()
