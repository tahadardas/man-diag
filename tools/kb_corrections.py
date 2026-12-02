#!/usr/bin/env python3
"""
Data corrections applied on top of the legacy generated fault-code catalogue.

Why this exists (see docs/BUG_FIX_REPORT.md):
 * The legacy 23 records were never traced to a verifiable document page and carried invented FMI values.
 * The same MAN number (03063, 03200, 03201 ...) means different things in different control units.

Policy
 * Legacy records are re-classified: MAN-manufacturer codes -> UNVERIFIED, generic SAE J1939 SPN titles -> REFERENCE_ONLY.
 * Legacy FMI values were not sourced -> moved from the key into fmiNotesAr (key.fmi = None => generic FMI).
 * Per-module replacement records below carry ONLY what the maintainer brief states (title/page). No steps, no values.
   They stay UNVERIFIED until someone confirms the page in MAN SD 812a / T18 EDC7 (this tooling had no access to them).
"""

SD812A = "81.99596-4772"      # MAN SD 812a en, 2006, 203 pages
T18_EDC7 = "81.99298-6842"    # MAN T18 EDC7 Common Rail, 6th edition


def extra_sources():
    def src(sid, title, doc, rev, page, url):
        return {
            "sourceId": sid, "sourceTitle": title, "sourceUrl": url, "documentNumber": doc,
            "documentRevision": rev, "pageNumber": page, "manufacturer": "MAN Truck & Bus SE",
            "verificationStatus": "REFERENCE_ONLY",  # claim of the brief; page not independently re-read
            "applicableVehicleIds": [], "applicableEngineIds": [], "applicableModuleIds": [], "verificationDate": None,
        }
    return [
        src("SRC_MAN_SD812A_DOC", "MAN SD 812a en — Fault Messages (2006)", SD812A, "2006", None,
            "https://www.truckspares365.co.uk/hub/wp-content/uploads/2022/08/MAN-Fault-Messages-PDF-Manual.pdf"),
        src("SRC_MAN_SD812A_P41", "MAN SD 812a en — Fault Messages (2006), p.41", SD812A, "2006", "41",
            "https://www.truckspares365.co.uk/hub/wp-content/uploads/2022/08/MAN-Fault-Messages-PDF-Manual.pdf"),
        src("SRC_MAN_SD812A_P63", "MAN SD 812a en — Fault Messages (2006), p.63", SD812A, "2006", "63",
            "https://www.truckspares365.co.uk/hub/wp-content/uploads/2022/08/MAN-Fault-Messages-PDF-Manual.pdf"),
        src("SRC_MAN_T18_EDC7_P305", "MAN T18 EDC7 Common Rail (6th ed.), p.305", T18_EDC7, "6", "305", None),
        src("SRC_MAN_T18_EDC7_P358", "MAN T18 EDC7 Common Rail (6th ed.), p.358", T18_EDC7, "6", "358", None),
    ]


def _rec(fid, module, variant, code, title_ar, title_en, desc, refs, note):
    return {
        "id": fid,
        "key": {"manufacturer": "MAN", "vehicleGeneration": "ALL", "engineVariant": "ALL", "moduleVariant": variant,
                "codeSystem": "MAN_MANUFACTURER", "code": code, "fmi": None, "softwareApplicability": "ALL"},
        "issuingModuleCode": module,
        "titleAr": title_ar, "titleEn": title_en, "descriptionAr": desc,
        "fmiNotesAr": "FMI غير مذكور في المصدر المراجع — لا يُفترض FMI.",
        "severity": "MEDIUM",
        "symptomsAr": [], "possibleCausesAr": [], "relatedSensorIds": [], "relatedComponentNamesAr": [],
        "relatedDiagramIds": [], "diagnosticStepsAr": [], "expectedValuesAr": [], "possibleRepairsAr": [],
        "postRepairVerificationAr": [], "relatedFaultCodes": [],
        "sharedCircuitTag": None, "diagnosticTreeId": None,
        "sourceRefs": refs, "verificationStatus": "UNVERIFIED",
        "titleDe": None, "coverageStatus": "CODE_DEFINITION_ONLY", "warningLamp": None,
        "monitoringStrategyAr": None, "faultEffectsAr": [], "genericFmiMeaningAr": None,
        "manufacturerSpecificFmiMeaningAr": None, "hardwareApplicability": "ALL",
        "fieldSources": {"title": {"sourceRefs": refs, "verificationStatus": "UNVERIFIED"}},
        "_note": note,
    }


def replacement_records():
    p41, p63 = ["SRC_MAN_SD812A_P41"], ["SRC_MAN_SD812A_P63"]
    r = []
    r.append(_rec("fc_edc_03063", "EDC", "EDC", "03063", "عدم اكتمال مرحلة التشغيل اللاحق (Post-run)", "Post-run phase not completed",
                  "وفق إفادة المراجعة لـ MAN SD 812a: مرحلة التشغيل اللاحق لوحدة EDC لم تكتمل. التفاصيل لم تُستخرج بعد.", ["SRC_MAN_SD812A_DOC"], "page not stated in brief"))
    r.append(_rec("fc_ffr_03063", "FFR", "FFR", "03063", "انتهاء مهلة استقبال رسالة EDC2", "EDC2 message receive timeout",
                  "وفق MAN SD 812a ص.41: FFR 03063 = تجاوز زمن استقبال رسالة EDC2. (التعريف السابق 'فقدان EEC1' خاطئ وتم حذفه.)", p41, "SD812a p41"))
    r.append(_rec("fc_ecas_03063", "ECAS", "ECAS", "03063", "رسالة EEC1", "EEC1 message",
                  "وفق إفادة المراجعة لـ MAN SD 812a: ECAS 03063 يتعلق برسالة EEC1. نص العطل الكامل لم يُستخرج بعد.", ["SRC_MAN_SD812A_DOC"], "page not stated in brief"))
    r.append(_rec("fc_ecas_03200", "ECAS", "ECAS", "03200", "تغذية أو تغذية راجعة لصمامات النظام", "System valves supply / feedback",
                  "وفق MAN SD 812a ص.63: ECAS 03200 = تغذية أو تغذية راجعة لصمامات النظام.", p63, "SD812a p63"))
    r.append(_rec("fc_ffr_03200", "FFR", "FFR", "03200", "رسالة ETC1 — البايت الرابع", "ETC1 message, byte 4",
                  "وفق MAN SD 812a ص.63: FFR 03200 = رسالة ETC1، البايت الرابع.", p63, "SD812a p63"))
    r.append(_rec("fc_ebs_03200", "EBS", "EBS", "03200", "سجل يتعلق بوحدة تنظيم ضغط المحور الخلفي الأيسر", "Rear-left axle pressure regulator related",
                  "وفق MAN SD 812a ص.63: EBS 03200 مرتبط بوحدة تنظيم ضغط المحور الخلفي الأيسر. (التعريف السابق العام وخلطه بين الوحدات تم حذفه.)", p63, "SD812a p63"))
    r.append(_rec("fc_zbr2_03201", "ZBR", "ZBR2", "03201", "مراقبة انخفاض ضغط الهواء عند الفلتر", "Air pressure drop monitoring at filter",
                  "وفق MAN SD 812a ص.63: ZBR2 03201 = مراقبة انخفاض ضغط الهواء عند الفلتر.", p63, "SD812a p63"))
    r.append(_rec("fc_ebs_03201", "EBS", "EBS", "03201", "خلل دائرة حساس عجلة مرتبط بوحدة ضغط المحور الخلفي الأيسر", "Wheel sensor circuit fault (rear-left pressure module)",
                  "وفق MAN SD 812a ص.63: EBS 03201.", p63, "SD812a p63"))
    r.append(_rec("fc_ecas_03201", "ECAS", "ECAS", "03201", "صمام التعليق الخلفي الأيسر", "Rear-left suspension valve",
                  "وفق MAN SD 812a ص.63: ECAS 03201.", p63, "SD812a p63"))
    r.append(_rec("fc_ffr_03201", "FFR", "FFR", "03201", "رسالة ETC1 — البايتان الخامس والسادس", "ETC1 message, bytes 5-6",
                  "وفق MAN SD 812a ص.63: FFR 03201.", p63, "SD812a p63"))
    r.append(_rec("fc_ehla_03201", "EHLA", "EHLA", "03201", "مخرج صمام", "Valve output",
                  "وفق MAN SD 812a ص.63: EHLA 03201.", p63, "SD812a p63"))
    r.append(_rec("fc_obdu_03201", "OBDU", "OBDU", "03201", "ضغط الشحن", "Charge pressure",
                  "وفق MAN SD 812a ص.63: OBDU 03201.", p63, "SD812a p63"))
    r.append(_rec("fc_edc_03929", "EDC", "EDC7C32", "03929", "مراقبة EGR بواسطة Lambda", "EGR monitoring via lambda",
                  "وفق MAN T18 EDC7 (الإصدار 6) ص.358: مراقبة EGR بواسطة Lambda. ظهور الكود لا يعني تلقائياً تقييد العزم؛ تفاصيل Fault Effects تُستخرج من الدليل.", ["SRC_MAN_T18_EDC7_P358"], "T18 p358"))
    for x in r:
        x.pop("_note", None)
    return r


GENERIC_SAE_REFERENCE_CODES = {"00094", "00100", "00102", "00105", "00110", "00190", "00171", "00091", "00651", "04094", "05246", "P0087"}
REPLACED_IDS = {"fc_ffr_03063", "fc_ebs_03200"}


def apply(fault_codes, sources):
    out = []
    for f in fault_codes:
        if f["id"] in REPLACED_IDS:
            continue
        g = dict(f)
        key = dict(g["key"])
        old_fmi = key.get("fmi")
        key["fmi"] = None
        g["key"] = key
        g["fmiNotesAr"] = (f"قيمة FMI الافتراضية السابقة ({old_fmi}) لم تكن موثقة من مصدر وأُزيلت من المفتاح؛ "
                           "يُقبل أي FMI ويُعرض هذا التعريف كتعريف عام.") if old_fmi is not None else g.get("fmiNotesAr")
        if g["key"]["code"] in GENERIC_SAE_REFERENCE_CODES:
            g["verificationStatus"] = "REFERENCE_ONLY"
        else:
            g["verificationStatus"] = "UNVERIFIED"
        g["coverageStatus"] = "DIAGNOSTIC_PLAN" if g.get("diagnosticStepsAr") else "CODE_DEFINITION_ONLY"
        g["fieldSources"] = {"title": {"sourceRefs": g.get("sourceRefs", []), "verificationStatus": g["verificationStatus"]}}
        if g["id"] == "fc_edc_03779":
            g["descriptionAr"] = ("وفق MAN T18 EDC7 (الإصدار 6) ص.305: مراقبة تسريب الضغط العالي عبر تعويض كمية الوقود. "
                                  "معاني FMI الخاصة بـ MAN تُستخرج من الدليل نفسه وليست معنى SAE العام.")
            g["sourceRefs"] = ["SRC_MAN_T18_EDC7_P305"]
            g["monitoringStrategyAr"] = "مراقبة تسريب الضغط العالي عبر تعويض كمية الوقود (MProp)."
        out.append(g)
    out.extend(replacement_records())
    # relatedFaultCodes keep numeric strings only (module-qualified meaning is resolved by the engine)
    return out, sources + extra_sources()


import re as _re
_PAGE_RE = _re.compile(r"^\d+(\s*[-\u2013,]\s*\d+)*$")


def is_verifiable_source(src):
    """Mirror of KnowledgeBaseValidator.isVerifiableSource: document number AND a real page number."""
    return bool(src.get("documentNumber")) and bool(src.get("pageNumber")) and bool(_PAGE_RE.match(str(src["pageNumber"]).strip()))


def downgrade_unverifiable(items, ok_sources, fallback_refs=None):
    """VERIFIED_OEM / VERIFIED_SUPPLIER without a verifiable source -> REFERENCE_ONLY (in place)."""
    for it in items:
        if it.get("verificationStatus") in ("VERIFIED_OEM", "VERIFIED_SUPPLIER"):
            refs = it.get("sourceRefs") or fallback_refs or []
            if not any(r in ok_sources for r in refs):
                it["verificationStatus"] = "REFERENCE_ONLY"
