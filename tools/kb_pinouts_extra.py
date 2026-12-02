#!/usr/bin/env python3
"""Expanded ECU Connectors, Pinouts (EDC7C32, EDC17CV42, FFR, PTM, ZBR2, EBS5, ECAS, TCU, SCR) & Pin-Level Diagrams."""


def _epin(
    pid, mod, conn, num, row, col, fn_ar, fn_en, sig, direction,
    volt, cond="الكونتاك ON", ref="Terminal 31", wire=None, fuse=None,
    faults=None, steps=None, refs=None, ver="REFERENCE_ONLY"
):
    return {
        "id": pid,
        "moduleVariantId": mod,
        "connectorId": conn,
        "pinNumber": num,
        "row": row,
        "col": col,
        "connectorView": "MATING_FACE",
        "functionAr": fn_ar,
        "functionEn": fn_en,
        "signalType": sig,
        "direction": direction,
        "wireColor": None,
        "wireNumber": wire,
        "expectedVoltageAr": volt,
        "measurementConditionAr": cond,
        "referencePointAr": ref,
        "connectedComponentId": None,
        "connectedPinId": None,
        "fuseOrRelay": fuse,
        "relatedFaultCodes": faults or [],
        "multimeterCheckStepsAr": steps or [],
        "measurementSpecIds": [],
        "sourceRefs": refs or ["SRC_MAN_PORTAL"],
        "verificationStatus": ver,
    }


def enrich_control_units_and_connectors(control_units, connectors):
    by_conn = {c["id"]: c for c in connectors}

    # 1. Enrich EDC7C32 Connector A (add functional reference pins alongside verified Bosch power/GND pins)
    if "conn_edc7_a" in by_conn:
        c = by_conn["conn_edc7_a"]
        c["rows"] = 4
        c["cols"] = 4
        c["pins"].extend([
            _epin("pin_edc7_a16", "ecu_edc7c32", "conn_edc7_a", "A16", 0, 1,
                  "تحكم وحدة معايرة الوقود MProp / ZME (مرجعي)", "MProp / ZME Fuel Metering Control (Ref)",
                  "24V PWM", "OUTPUT", "PWM 180–200 Hz (~3Ω ملف مفصول)", "المحرك يعمل (سلو)", "Terminal 31",
                  "MProp", None, ["03776", "03779"], ["افصل الفيشة وقس مقاومة ملف MProp (2.6–3.5 Ω)."], ["SRC_BOSCH_EDC7C32"], "REFERENCE_ONLY"),
            _epin("pin_edc7_a19", "ecu_edc7c32", "conn_edc7_a", "A19", 0, 3,
                  "تحكم ريليه التغذية الرئيسي K171 (أرضي تحكم — مرجعي)", "Main Relay K171 Low-Side Ctrl (Ref)",
                  "Low-Side Switch", "OUTPUT", "~0.2V عند التفعيل / 24V عند السكون", "الكونتاك ON", "Terminal 31",
                  "K171-85", "ريليه K171", ["03063"], ["تحقق من سحب الريليه K171 عند فتح الكونتاك وتأخر فصله بعد الإطفاء."], ["SRC_BOSCH_EDC7C32"], "REFERENCE_ONLY"),
            _epin("pin_edc7_a25", "ecu_edc7c32", "conn_edc7_a", "A25", 1, 1,
                  "تغذية الحساسات المرجعية 5V #1 (المسطرة/التيربو/الزيت — مرجعي)", "5V Sensor Reference Supply #1 (Ref)",
                  "5V DC Ref", "POWER", "5.0 V ± 0.1 V DC", "الكونتاك ON", "أرضي الحساسات A26",
                  "5V-REF1", None, ["03776", "00102", "00100"], ["أي هبوط عن 4.8V يشير لقصر في أحد الحساسات المشتركة على الخط."], ["SRC_BOSCH_EDC7C32"], "REFERENCE_ONLY"),
            _epin("pin_edc7_a26", "ecu_edc7c32", "conn_edc7_a", "A26", 1, 3,
                  "أرضي الحساسات المعزول Sensor GND #1 (مرجعي)", "Isolated Sensor Ground #1 (Ref)",
                  "Sensor Ground", "GROUND", "< 0.05 V مقابل سالب البطارية", "الكونتاك ON", "سالب البطارية",
                  "SGND1", None, ["03776", "00102"], ["افحص هبوط الجهد على أرضي الحساسات؛ لا تربطه مباشرة بالشاصي."], ["SRC_BOSCH_EDC7C32"], "REFERENCE_ONLY"),
            _epin("pin_edc7_a37", "ecu_edc7c32", "conn_edc7_a", "A37", 3, 2,
                  "شبكة نقل الحركة T-CAN High (اتصال FFR / PTM — مرجعي)", "Powertrain T-CAN High (to FFR/PTM - Ref)",
                  "CAN High (ISO 11898)", "BIDIRECTIONAL", "2.5 – 3.5 V DC | 60Ω بدون بطارية", "فحص مقاومة والبطارية مفصولة", "Terminal 31",
                  "T-CAN-H", None, ["03063", "03088"], ["افصل البطارية وقس المقاومة بين A37 و A38 (60 Ω سليم)."], ["SRC_ISO_11898"], "REFERENCE_ONLY"),
            _epin("pin_edc7_a38", "ecu_edc7c32", "conn_edc7_a", "A38", 3, 3,
                  "شبكة نقل الحركة T-CAN Low (اتصال FFR / PTM — مرجعي)", "Powertrain T-CAN Low (to FFR/PTM - Ref)",
                  "CAN Low (ISO 11898)", "BIDIRECTIONAL", "1.5 – 2.5 V DC | 60Ω بدون بطارية", "فحص مقاومة والبطارية مفصولة", "Terminal 31",
                  "T-CAN-L", None, ["03063", "03088"], ["تحقق من عدم وجود قصر بين CAN-L والأرضي أو +24V."], ["SRC_ISO_11898"], "REFERENCE_ONLY"),
        ])

    # 2. Enrich EDC7C32 Connector B (3x4 = 12 interactive pins)
    if "conn_edc7_b" in by_conn:
        c = by_conn["conn_edc7_b"]
        c["rows"] = 3
        c["cols"] = 4
        # Reposition existing pins neatly on 3x4 grid
        pos_map = {"pin_edc7_b01": (0, 0), "pin_edc7_b25": (0, 1), "pin_edc7_b36": (0, 3), "pin_edc7_b_unverified_rail": (2, 3)}
        for p in c["pins"]:
            if p["id"] in pos_map:
                p["row"], p["col"] = pos_map[p["id"]]
        c["pins"].extend([
            _epin("pin_edc7_b24", "ecu_edc7c32", "conn_edc7_b", "B24", 0, 2,
                  "شبكة CAN العادم — خط CAN Low (مكمل لـ B25 — مرجعي)", "Exhaust Aftertreatment CAN Low (Ref)",
                  "CAN Low", "BIDIRECTIONAL", "1.5 – 2.5 V DC | 60Ω مع B25 بدون بطارية", "فصل البطارية للأوم", "Terminal 31",
                  "EXH-CAN-L", None, ["04094", "03063"], ["قس المقاومة بين B25 و B24 بعد فصل البطارية (60 Ω)."], ["SRC_BOSCH_EDC7C32"], "REFERENCE_ONLY"),
            _epin("pin_edc7_b05", "ecu_edc7c32", "conn_edc7_b", "B05", 1, 0,
                  "إشارة حساس الكرنك (الحدافة) الموجبة Crank + (مرجعي)", "Crankshaft Speed Sensor + (Ref)",
                  "AC Sine Wave", "INPUT", "1.5 – 15 V AC أثناء الدوران (~860Ω مفصول)", "أثناء التدوير / التشغيل", "B06 تفاضلي",
                  "CRK+", None, ["00190"], ["قس مقاومة ملف الكرنك بين B05 و B06 بعد فصل الفيشة."], ["SRC_BOSCH_EDC7C32"], "REFERENCE_ONLY"),
            _epin("pin_edc7_b06", "ecu_edc7c32", "conn_edc7_b", "B06", 1, 1,
                  "مرجع حساس الكرنك السالب Crank - (مرجعي)", "Crankshaft Speed Sensor - (Ref)",
                  "AC Return", "GROUND", "مرجع تفاضلي معزول", "أثناء التدوير", "B05",
                  "CRK-", None, ["00190"], ["تحقق من عدم وجود قصر بين طرفي الكرنك وجسم المحرك."], ["SRC_BOSCH_EDC7C32"], "REFERENCE_ONLY"),
            _epin("pin_edc7_b11", "ecu_edc7c32", "conn_edc7_b", "B11", 1, 2,
                  "إشارة حساس الكامات (التزامن/الطور — مرجعي)", "Camshaft Phase Signal (Ref)",
                  "Inductive / Hall", "INPUT", "نبضة تزامن 1:2 مع الكرنك", "المحرك يعمل", "أرضي الحساس",
                  "CAM+", None, ["00190", "03004"], ["افحص التزامن بالأوسيلوسكوب ثنائي القناة مع B05."], ["SRC_BOSCH_EDC7C32"], "REFERENCE_ONLY"),
            _epin("pin_edc7_b14", "ecu_edc7c32", "conn_edc7_b", "B14", 1, 3,
                  "إشارة حساس ضغط التيربو Boost / TMAP (مرجعي)", "Boost Pressure Signal (Ref)",
                  "0.5–4.5V Analog", "INPUT", "1.1–1.4V توقف | حتى 4.0V تحت الحمل", "الكونتاك ON / تشغيل", "A26",
                  "BOOST", None, ["00102", "00105"], ["قارن قراءة الضغط عند التوقف بالضغط الجوي (~1 بار)."], ["SRC_BOSCH_EDC7C32"], "REFERENCE_ONLY"),
            _epin("pin_edc7_b18", "ecu_edc7c32", "conn_edc7_b", "B18", 2, 0,
                  "إشارة حساس حرارة مياه التبريد ECT (مرجعي)", "Coolant Temp ECT Signal (Ref)",
                  "NTC 5V Pull-up", "INPUT", "3.2V (20°C) → 1.1V (80°C) | 5V قطع", "الكونتاك ON", "A26",
                  "ECT", None, ["00110"], ["افحص 5V Pull-up عند فصل فيشة حساس الحرارة."], ["SRC_BOSCH_EDC7C32"], "REFERENCE_ONLY"),
            _epin("pin_edc7_b20", "ecu_edc7c32", "conn_edc7_b", "B20", 2, 1,
                  "إشارة حساس ضغط زيت المحرك (مرجعي)", "Engine Oil Pressure Signal (Ref)",
                  "0.5–4.5V Analog", "INPUT", "0.5V (0 بار) | ~2.0V (سلو) | ~3.8V (عالي)", "الكونتاك ON / تشغيل", "A26",
                  "OIL-P", None, ["00100", "03082"], ["قراءة > 0.7V والمحرك متوقف تسبب كود معقولية SPN 03082."], ["SRC_BOSCH_EDC7C32"], "REFERENCE_ONLY"),
            _epin("pin_edc7_b28", "ecu_edc7c32", "conn_edc7_b", "B28", 2, 2,
                  "إشارة حساس ضغط المسطرة Rail Pressure (مرجعي)", "Rail Pressure Signal (Ref)",
                  "0.5–4.5V Analog", "INPUT", "0.50V (0 بار) | ~1.3V (سلو) | ~4.0V (حمل)", "الكونتاك ON / سلو", "A26",
                  "RAIL-P", None, ["03776", "03779"], ["تأكد من 0.5V بدقة قبل التدوير وتحقق من عدم تسرب الزيت للفيشة."], ["SRC_BOSCH_EDC7C32"], "REFERENCE_ONLY"),
        ])

    # 3. Add EDC7C32 Connector C (16-pin High-Voltage Injectors Bank)
    conn_edc7_c = {
        "id": "conn_edc7_c",
        "moduleVariantId": "ecu_edc7c32",
        "name": "Connector C — فيشة البخاخات عالية الجهد (Bank 1 & 2)",
        "roleAr": "مخارج تشغيل بخاخات Common Rail للأسطوانات 1–6 (تحذير: جهد نبضي مرتفع 48V–80V!)",
        "pinCount": 16,
        "rows": 2,
        "cols": 6,
        "defaultView": "MATING_FACE",
        "lockOrientationAr": "فيشة البخاخات الصغيرة (16 طرف) في Bosch EDC7C32 — خطر صدمة كهربائية أثناء التشغيل",
        "numberingNoteAr": "أطراف مرجعية لمجموعتي البخاخات (Bank 1: أسطوانات 1-2-3 | Bank 2: أسطوانات 4-5-6). افصل البطارية قبل فحص المقاومة (مقاومة البخاخ الملفّي عادة ~0.4–1.0 Ω).",
        "pins": [
            _epin("pin_edc7_c01", "ecu_edc7c32", "conn_edc7_c", "C01", 0, 0, "بخاخ الأسطوانة 1 — موجب Bank 1 (HS1)", "Injector Cyl 1 High-Side", "48–80V Peak", "OUTPUT", "نبضة حقن عالية الجهد (مقاومة الملف ~0.5Ω مفصول)", "فصل البطارية للأوم", "C02", "INJ1+", None, ["03063"], ["لا تقس بأفوميتر عادي على وضع الأوم أثناء التشغيل!"], ["SRC_BOSCH_EDC7C32"], "REFERENCE_ONLY"),
            _epin("pin_edc7_c02", "ecu_edc7c32", "conn_edc7_c", "C02", 1, 0, "بخاخ الأسطوانة 1 — تحكم سالب (LS1)", "Injector Cyl 1 Low-Side", "PWM Peak-Hold", "OUTPUT", "تحكم حقن من EDC", "أوسيلوسكوب فقط", "أرضي", "INJ1-", None, [], ["افحص العزل بين السلك وجسم الرأس (> 1 MΩ)."], ["SRC_BOSCH_EDC7C32"], "REFERENCE_ONLY"),
            _epin("pin_edc7_c03", "ecu_edc7c32", "conn_edc7_c", "C03", 0, 1, "بخاخ الأسطوانة 2 — موجب Bank 1 (HS2)", "Injector Cyl 2 High-Side", "48–80V Peak", "OUTPUT", "نبضة حقن عالية الجهد (~0.5Ω مفصول)", "فصل البطارية للأوم", "C04", "INJ2+", None, [], ["تأكد من إحكام صواميل سلك البخاخ تحت غطاء التاكيهات."], ["SRC_BOSCH_EDC7C32"], "REFERENCE_ONLY"),
            _epin("pin_edc7_c04", "ecu_edc7c32", "conn_edc7_c", "C04", 1, 1, "بخاخ الأسطوانة 2 — تحكم سالب (LS2)", "Injector Cyl 2 Low-Side", "PWM Peak-Hold", "OUTPUT", "تحكم حقن من EDC", "أوسيلوسكوب فقط", "أرضي", "INJ2-", None, [], [], ["SRC_BOSCH_EDC7C32"], "REFERENCE_ONLY"),
            _epin("pin_edc7_c05", "ecu_edc7c32", "conn_edc7_c", "C05", 0, 2, "بخاخ الأسطوانة 3 — موجب Bank 1 (HS3)", "Injector Cyl 3 High-Side", "48–80V Peak", "OUTPUT", "نبضة حقن عالية الجهد (~0.5Ω مفصول)", "فصل البطارية للأوم", "C06", "INJ3+", None, [], [], ["SRC_BOSCH_EDC7C32"], "REFERENCE_ONLY"),
            _epin("pin_edc7_c06", "ecu_edc7c32", "conn_edc7_c", "C06", 1, 2, "بخاخ الأسطوانة 3 — تحكم سالب (LS3)", "Injector Cyl 3 Low-Side", "PWM Peak-Hold", "OUTPUT", "تحكم حقن من EDC", "أوسيلوسكوب فقط", "أرضي", "INJ3-", None, [], [], ["SRC_BOSCH_EDC7C32"], "REFERENCE_ONLY"),
            _epin("pin_edc7_c07", "ecu_edc7c32", "conn_edc7_c", "C07", 0, 3, "بخاخ الأسطوانة 4 — موجب Bank 2 (HS4)", "Injector Cyl 4 High-Side", "48–80V Peak", "OUTPUT", "نبضة حقن عالية الجهد (~0.5Ω مفصول)", "فصل البطارية للأوم", "C08", "INJ4+", None, [], [], ["SRC_BOSCH_EDC7C32"], "REFERENCE_ONLY"),
            _epin("pin_edc7_c08", "ecu_edc7c32", "conn_edc7_c", "C08", 1, 3, "بخاخ الأسطوانة 4 — تحكم سالب (LS4)", "Injector Cyl 4 Low-Side", "PWM Peak-Hold", "OUTPUT", "تحكم حقن من EDC", "أوسيلوسكوب فقط", "أرضي", "INJ4-", None, [], [], ["SRC_BOSCH_EDC7C32"], "REFERENCE_ONLY"),
            _epin("pin_edc7_c09", "ecu_edc7c32", "conn_edc7_c", "C09", 0, 4, "بخاخ الأسطوانة 5 — موجب Bank 2 (HS5)", "Injector Cyl 5 High-Side", "48–80V Peak", "OUTPUT", "نبضة حقن عالية الجهد (~0.5Ω مفصول)", "فصل البطارية للأوم", "C10", "INJ5+", None, [], [], ["SRC_BOSCH_EDC7C32"], "REFERENCE_ONLY"),
            _epin("pin_edc7_c10", "ecu_edc7c32", "conn_edc7_c", "C10", 1, 4, "بخاخ الأسطوانة 5 — تحكم سالب (LS5)", "Injector Cyl 5 Low-Side", "PWM Peak-Hold", "OUTPUT", "تحكم حقن من EDC", "أوسيلوسكوب فقط", "أرضي", "INJ5-", None, [], [], ["SRC_BOSCH_EDC7C32"], "REFERENCE_ONLY"),
            _epin("pin_edc7_c11", "ecu_edc7c32", "conn_edc7_c", "C11", 0, 5, "بخاخ الأسطوانة 6 — موجب Bank 2 (HS6)", "Injector Cyl 6 High-Side", "48–80V Peak", "OUTPUT", "نبضة حقن عالية الجهد (~0.5Ω مفصول)", "فصل البطارية للأوم", "C12", "INJ6+", None, [], [], ["SRC_BOSCH_EDC7C32"], "REFERENCE_ONLY"),
            _epin("pin_edc7_c12", "ecu_edc7c32", "conn_edc7_c", "C12", 1, 5, "بخاخ الأسطوانة 6 — تحكم سالب (LS6)", "Injector Cyl 6 Low-Side", "PWM Peak-Hold", "OUTPUT", "تحكم حقن من EDC", "أوسيلوسكوب فقط", "أرضي", "INJ6-", None, [], [], ["SRC_BOSCH_EDC7C32"], "REFERENCE_ONLY"),
        ],
        "sourceRefs": ["SRC_BOSCH_EDC7C32"],
        "verificationStatus": "REFERENCE_ONLY",
    }

    # 4. Expand FFR Connector X1 (3x4 = 12 pins) and add FFR Connector X2 (Pedal & Clutch/Gearbox, 2x4 = 8 pins)
    if "conn_ffr_x1" in by_conn:
        c = by_conn["conn_ffr_x1"]
        c["name"] = "FFR X1 — فيشة التغذية وشبكات CAN والتشغيل (18 Pin)"
        c["rows"] = 3
        c["cols"] = 4
        # Rename pinNumber labels cleanly so they fit crisp inside Canvas circles
        rename_ffr = {"pin_ffr_t30": ("X1/1", 0, 0), "pin_ffr_t15": ("X1/2", 0, 1), "pin_ffr_t31": ("X1/3", 0, 2), "pin_ffr_tcan_h": ("X1/4", 1, 0)}
        for p in c["pins"]:
            if p["id"] in rename_ffr:
                p["pinNumber"], p["row"], p["col"] = rename_ffr[p["id"]]
        c["pins"].extend([
            _epin("pin_ffr_tcan_l", "ecu_ffr", "conn_ffr_x1", "X1/5", 1, 1,
                  "شبكة نقل الحركة T-CAN Low (إلى EDC / TCU / EBS — مرجعي)", "Powertrain T-CAN Low (Ref)",
                  "CAN Low", "BIDIRECTIONAL", "1.5 – 2.5 V DC | 60Ω بدون بطارية", "فصل البطارية للأوم", "Terminal 31",
                  "T-CAN-L", None, ["03063", "03088"], ["افصل البطارية وقس المقاومة بين X1/4 و X1/5 (60 Ω)."], ["SRC_ISO_11898"], "REFERENCE_ONLY"),
            _epin("pin_ffr_mcan_h", "ecu_ffr", "conn_ffr_x1", "X1/6", 1, 2,
                  "شبكة الكابينة M-CAN High (إلى ZBR2 / INST — مرجعي)", "Vehicle M-CAN High (to ZBR2 - Ref)",
                  "CAN High", "BIDIRECTIONAL", "2.5 – 3.5 V DC", "الكونتاك ON", "Terminal 31",
                  "M-CAN-H", None, ["03063"], ["تحقق من استمرارية خط M-CAN بين FFR و ZBR2."], ["SRC_MAN_PORTAL"], "REFERENCE_ONLY"),
            _epin("pin_ffr_mcan_l", "ecu_ffr", "conn_ffr_x1", "X1/7", 1, 3,
                  "شبكة الكابينة M-CAN Low (إلى ZBR2 / INST — مرجعي)", "Vehicle M-CAN Low (to ZBR2 - Ref)",
                  "CAN Low", "BIDIRECTIONAL", "1.5 – 2.5 V DC", "الكونتاك ON", "Terminal 31",
                  "M-CAN-L", None, ["03063"], [], ["SRC_MAN_PORTAL"], "REFERENCE_ONLY"),
            _epin("pin_ffr_kline", "ecu_ffr", "conn_ffr_x1", "X1/8", 0, 3,
                  "خط التشخيص K-Line إلى مقبس OBD X200 (مرجعي)", "Diagnostic K-Line to X200 (Ref)",
                  "KWP2000", "BIDIRECTIONAL", "~22–24V عند السكون / نبضي أثناء الفحص", "الكونتاك ON", "Terminal 31",
                  "K-LINE", None, [], ["تأكد من وصول خط K-Line عند فشل اتصال جهاز الفحص في TGA."], ["SRC_MAN_PORTAL"], "REFERENCE_ONLY"),
            _epin("pin_ffr_t50", "ecu_ffr", "conn_ffr_x1", "X1/9", 2, 0,
                  "أمر تشغيل المارش Terminal 50 (بشرط الحياد N — مرجعي)", "Starter Enable Terminal 50 (Ref)",
                  "24V Output", "OUTPUT", "24V أثناء التدوير (0V إذا لم يتحقق شرط الحياد)", "وضع Start", "Terminal 31",
                  "50000", "ريليه المارش", [], ["إذا لم يعمل المارش تحقق من إشارة الحياد N في X2/7 أولاً."], ["SRC_MAN_PORTAL"], "REFERENCE_ONLY"),
            _epin("pin_ffr_evb", "ecu_ffr", "conn_ffr_x1", "X1/10", 2, 1,
                  "مفتاح طلب فرامل المحرك / الريتاردر EVB (مرجعي)", "Engine Brake / EVB Request (Ref)",
                  "Switch Input", "INPUT", "24V عند التفعيل / 0V عند الإطفاء", "الكونتاك ON", "Terminal 31",
                  "EVB-REQ", None, [], [], ["SRC_MAN_PORTAL"], "REFERENCE_ONLY"),
            _epin("pin_ffr_cruise", "ecu_ffr", "conn_ffr_x1", "X1/11", 2, 2,
                  "مفاتيح مثبت السرعة وذراع عمود القيادة (مرجعي)", "Cruise Control Stalk Input (Ref)",
                  "Switched/Coded", "INPUT", "يتغير حسب زر Set+ / Set- / Off", "الكونتاك ON", "Terminal 31",
                  "CRUISE", None, [], ["افحص استجابة الأزرار مباشرة في Live Data لوحدة FFR."], ["SRC_MAN_PORTAL"], "REFERENCE_ONLY"),
            _epin("pin_ffr_pto", "ecu_ffr", "conn_ffr_x1", "X1/12", 2, 3,
                  "طلب تشغيل مأخذ القدرة PTO / حدود RPM (مرجعي)", "PTO Activation Request (Ref)",
                  "Switch Input", "INPUT", "24V عند التفعيل", "الكونتاك ON", "Terminal 31",
                  "PTO", None, [], [], ["SRC_MAN_PORTAL"], "REFERENCE_ONLY"),
        ])

    conn_ffr_x2 = {
        "id": "conn_ffr_x2",
        "moduleVariantId": "ecu_ffr",
        "name": "FFR X2 — فيشة دعسة الوقود والدبرياج والقير (18 Pin)",
        "roleAr": "قراءة قناتي دعسة الوقود، حساس شوط الدبرياج، ومفاتيح الحياد والرجوع للخلف",
        "pinCount": 18,
        "rows": 2,
        "cols": 4,
        "defaultView": "MATING_FACE",
        "lockOrientationAr": "فيشة FFR الوسطى X2 (تحقق من مخطط VIN قبل القياس)",
        "numberingNoteAr": "أطراف مرجعية لوظائف دعسة الوقود والدبرياج في FFR؛ استورد مخطط الشاصي للترقيم الدقيق.",
        "pins": [
            _epin("pin_ffr_x2_1", "ecu_ffr", "conn_ffr_x2", "X2/1", 0, 0, "تغذية حساس دعسة الوقود (5V/8V — مرجعي)", "Accelerator Pedal Supply (Ref)", "Power", "POWER", "5.0V أو 8.0V حسب الجيل", "الكونتاك ON", "X2/2", "PED+", None, ["00091"], ["قس الجهد المستقر بين X2/1 و X2/2."], ["SRC_MAN_PORTAL"], "REFERENCE_ONLY"),
            _epin("pin_ffr_x2_2", "ecu_ffr", "conn_ffr_x2", "X2/2", 0, 1, "أرضي حساس دعسة الوقود المعزول (مرجعي)", "Accelerator Pedal Ground (Ref)", "Ground", "GROUND", "0 V", "الكونتاك ON", "سالب البطارية", "PED-", None, ["00091"], [], ["SRC_MAN_PORTAL"], "REFERENCE_ONLY"),
            _epin("pin_ffr_x2_3", "ecu_ffr", "conn_ffr_x2", "X2/3", 0, 2, "إشارة دعسة الوقود القناة 1 (PWM1 — مرجعي)", "Pedal Signal Channel 1 (Ref)", "PWM", "INPUT", "PWM 15% (سلو) → 85% (دعسة كاملة)", "الكونتاك ON", "X2/2", "PWM1", None, ["00091"], ["تأكد من تغير النسبة بسلاسة دون انقطاع."], ["SRC_MAN_PORTAL"], "REFERENCE_ONLY"),
            _epin("pin_ffr_x2_4", "ecu_ffr", "conn_ffr_x2", "X2/4", 0, 3, "إشارة دعسة الوقود القناة 2 (PWM2 عكسية — مرجعي)", "Pedal Signal Channel 2 (Ref)", "PWM", "INPUT", "PWM 85% (سلو) → 15% (دعسة كاملة)", "الكونتاك ON", "X2/2", "PWM2", None, ["00091"], ["مجموع PWM1 + PWM2 يجب أن يبقى ثابتاً تقريباً (~100%)."], ["SRC_MAN_PORTAL"], "REFERENCE_ONLY"),
            _epin("pin_ffr_x2_5", "ecu_ffr", "conn_ffr_x2", "X2/5", 1, 0, "مفتاح السلو / Kickdown للدعسة (مرجعي)", "Pedal Idle / Kickdown Switch (Ref)", "Digital", "INPUT", "يتغير عند تحرير الدواسة تماماً", "الكونتاك ON", "Terminal 31", "IDLE-SW", None, ["00091"], [], ["SRC_MAN_PORTAL"], "REFERENCE_ONLY"),
            _epin("pin_ffr_x2_6", "ecu_ffr", "conn_ffr_x2", "X2/6", 1, 1, "إشارة حساس شوط الدبرياج (مرجعي)", "Clutch Travel Signal (Ref)", "Analog/PWM", "INPUT", "يتغير بسلاسة من 0% إلى 100%", "الكونتاك ON", "أرضي", "CLUTCH", None, ["00598", "03192"], [], ["SRC_MAN_PORTAL"], "REFERENCE_ONLY"),
            _epin("pin_ffr_x2_7", "ecu_ffr", "conn_ffr_x2", "X2/7", 1, 2, "مفتاح وضع الحياد في القير Neutral (مرجعي)", "Gearbox Neutral Switch (Ref)", "Switch", "INPUT", "مغلق في الحياد N (شرط تشغيل المارش)", "الكونتاك ON", "Terminal 31", "NEUT", None, [], ["تلف هذا المفتاح يمنع تشغيل المارش تماماً."], ["SRC_MAN_PORTAL"], "REFERENCE_ONLY"),
            _epin("pin_ffr_x2_8", "ecu_ffr", "conn_ffr_x2", "X2/8", 1, 3, "مفتاح غيار الرجوع للخلف Reverse (مرجعي)", "Reverse Gear Switch (Ref)", "Switch", "INPUT", "مغلق عند تعشيق R", "الكونتاك ON", "Terminal 31", "REV", None, [], [], ["SRC_MAN_PORTAL"], "REFERENCE_ONLY"),
        ],
        "sourceRefs": ["SRC_MAN_PORTAL"],
        "verificationStatus": "REFERENCE_ONLY",
    }

    # 5. EDC17CV42 Connectors (Vehicle + Engine)
    conn_edc17_veh = {
        "id": "conn_edc17_veh",
        "moduleVariantId": "ecu_edc17cv42",
        "name": "EDC17CV42 K-Plug — فيشة المركبة والتغذية وCAN (96 Pin)",
        "roleAr": "التغذية +30/+15، الأرضي 31، شبكة Powertrain CAN و Aftertreatment CAN",
        "pinCount": 96,
        "rows": 2,
        "cols": 5,
        "defaultView": "MATING_FACE",
        "lockOrientationAr": "فيشة الشاصي الكبرى لوحدة Bosch EDC17CV42 (يورو 6) — راجع مخطط VIN للترقيم النهائي",
        "numberingNoteAr": "خريطة مرجعية لأطراف الطاقة والشبكات في EDC17CV42؛ الطرف K90 غير موثق ويعتمد على الشاصي.",
        "pins": [
            _epin("pin_e17_k01", "ecu_edc17cv42", "conn_edc17_veh", "K01", 0, 0, "تغذية البطارية +30 (Terminal 30 #1 — مرجعي)", "Battery +30 #1 (Ref)", "24V Power", "POWER", "24.0 – 28.4 V", "الكونتاك ON", "Terminal 31", "30009", "فيوز EDC17", ["03063"], ["قس تحت الحمل بالنسبة للأرضي K02."], ["SRC_BOSCH_EDC17CV42"], "REFERENCE_ONLY"),
            _epin("pin_e17_k03", "ecu_edc17cv42", "conn_edc17_veh", "K03", 0, 1, "تغذية البطارية +30 (Terminal 30 #2 — مرجعي)", "Battery +30 #2 (Ref)", "24V Power", "POWER", "24.0 – 28.4 V", "الكونتاك ON", "Terminal 31", "30009", "فيوز EDC17", [], [], ["SRC_BOSCH_EDC17CV42"], "REFERENCE_ONLY"),
            _epin("pin_e17_k02", "ecu_edc17cv42", "conn_edc17_veh", "K02", 0, 2, "أرضي الوحدة Terminal 31 #1 (مرجعي)", "Power Ground 31 #1 (Ref)", "Ground", "GROUND", "هبوط جهد < 0.2 V", "الكونتاك ON", "سالب البطارية", "31000", None, [], [], ["SRC_BOSCH_EDC17CV42"], "REFERENCE_ONLY"),
            _epin("pin_e17_k04", "ecu_edc17cv42", "conn_edc17_veh", "K04", 0, 3, "أرضي الوحدة Terminal 31 #2 (مرجعي)", "Power Ground 31 #2 (Ref)", "Ground", "GROUND", "هبوط جهد < 0.2 V", "الكونتاك ON", "سالب البطارية", "31000", None, [], [], ["SRC_BOSCH_EDC17CV42"], "REFERENCE_ONLY"),
            _epin("pin_e17_k15", "ecu_edc17cv42", "conn_edc17_veh", "K15", 0, 4, "إشارة إيقاظ الكونتاك Terminal 15 (مرجعي)", "Ignition Wake-up KL15 (Ref)", "24V Switched", "INPUT", "0V OFF | 24V ON", "تبديل الكونتاك", "Terminal 31", "15000", "فيوز KL15", ["03063"], [], ["SRC_BOSCH_EDC17CV42"], "REFERENCE_ONLY"),
            _epin("pin_e17_k54", "ecu_edc17cv42", "conn_edc17_veh", "K54", 1, 0, "شبكة المحرك Powertrain CAN High (إلى PTM)", "Powertrain CAN High (to PTM)", "CAN-H", "BIDIRECTIONAL", "2.5–3.5V | 60Ω بدون بطارية", "فصل البطارية للأوم", "Terminal 31", "PT-CAN-H", None, ["03063"], ["قس 60 Ω بين K54 و K55 والبطارية مفصولة."], ["SRC_BOSCH_EDC17CV42"], "REFERENCE_ONLY"),
            _epin("pin_e17_k55", "ecu_edc17cv42", "conn_edc17_veh", "K55", 1, 1, "شبكة المحرك Powertrain CAN Low (إلى PTM)", "Powertrain CAN Low (to PTM)", "CAN-L", "BIDIRECTIONAL", "1.5–2.5V | 60Ω بدون بطارية", "فصل البطارية للأوم", "Terminal 31", "PT-CAN-L", None, ["03063"], [], ["SRC_BOSCH_EDC17CV42"], "REFERENCE_ONLY"),
            _epin("pin_e17_k72", "ecu_edc17cv42", "conn_edc17_veh", "K72", 1, 2, "شبكة معالجة العادم Aftertreatment CAN-H (SCR/NOx)", "Aftertreatment CAN High", "CAN-H", "BIDIRECTIONAL", "2.5–3.5V | 60Ω بدون بطارية", "فصل البطارية للأوم", "Terminal 31", "EXH-CAN-H", None, ["04094", "05246"], [], ["SRC_BOSCH_EDC17CV42"], "REFERENCE_ONLY"),
            _epin("pin_e17_k73", "ecu_edc17cv42", "conn_edc17_veh", "K73", 1, 3, "شبكة معالجة العادم Aftertreatment CAN-L (SCR/NOx)", "Aftertreatment CAN Low", "CAN-L", "BIDIRECTIONAL", "1.5–2.5V | 60Ω بدون بطارية", "فصل البطارية للأوم", "Terminal 31", "EXH-CAN-L", None, ["04094", "05246"], [], ["SRC_BOSCH_EDC17CV42"], "REFERENCE_ONLY"),
            _epin("pin_e17_k90", "ecu_edc17cv42", "conn_edc17_veh", "K90", 1, 4, None, None, None, "UNKNOWN", None, None, None, None, None, [], [], [], "MISSING"),
        ],
        "sourceRefs": ["SRC_BOSCH_EDC17CV42"],
        "verificationStatus": "REFERENCE_ONLY",
    }

    conn_edc17_eng = {
        "id": "conn_edc17_eng",
        "moduleVariantId": "ecu_edc17cv42",
        "name": "EDC17CV42 M-Plug — فيشة المحرك والحساسات وDPF (58 Pin)",
        "roleAr": "حساسات ضغط المسطرة، الكرنك، التيربو VGT، والضغط التفاضلي لفلتر DPF",
        "pinCount": 58,
        "rows": 2,
        "cols": 4,
        "defaultView": "MATING_FACE",
        "lockOrientationAr": "فيشة المحرك المدمجة في EDC17CV42 (يورو 6)",
        "numberingNoteAr": "أطراف مرجعية لوظائف محركات D2676/D1556/D3876 Euro 6 — راجع مخطط الشاصي قبل الفحص.",
        "pins": [
            _epin("pin_e17_m01", "ecu_edc17cv42", "conn_edc17_eng", "M01", 0, 0, "مجموعة البخاخات Bank 1 (تحذير جهد عالٍ — مرجعي)", "Injector Bank 1 High-Voltage", "High-V Pulse", "OUTPUT", "نبضة حقن (أوسيلوسكوب فقط)", "المحرك يعمل", "أرضي", "INJ-B1", None, [], [], ["SRC_BOSCH_EDC17CV42"], "REFERENCE_ONLY"),
            _epin("pin_e17_m02", "ecu_edc17cv42", "conn_edc17_eng", "M02", 0, 1, "مجموعة البخاخات Bank 2 (تحذير جهد عالٍ — مرجعي)", "Injector Bank 2 High-Voltage", "High-V Pulse", "OUTPUT", "نبضة حقن (أوسيلوسكوب فقط)", "المحرك يعمل", "أرضي", "INJ-B2", None, [], [], ["SRC_BOSCH_EDC17CV42"], "REFERENCE_ONLY"),
            _epin("pin_e17_m10", "ecu_edc17cv42", "conn_edc17_eng", "M10", 0, 2, "تغذية الحساسات 5V المرجعية (مرجعي)", "5V Sensor Ref Supply", "5V DC", "POWER", "5.0 V ± 0.1 V", "الكونتاك ON", "SGND", "5V-REF", None, ["03776"], [], ["SRC_BOSCH_EDC17CV42"], "REFERENCE_ONLY"),
            _epin("pin_e17_m11", "ecu_edc17cv42", "conn_edc17_eng", "M11", 0, 3, "إشارة حساس ضغط المسطرة Rail Pressure (مرجعي)", "Rail Pressure Signal", "0.5–4.5V", "INPUT", "0.5V توقف | ~1.3V سلو", "الكونتاك ON", "SGND", "RAIL-P", None, ["03776", "03779"], [], ["SRC_BOSCH_EDC17CV42"], "REFERENCE_ONLY"),
            _epin("pin_e17_m22", "ecu_edc17cv42", "conn_edc17_eng", "M22", 1, 0, "إشارة حساس الكرنك Crank + (مرجعي)", "Crankshaft Signal +", "AC / Hall", "INPUT", "نبضة دوران الكرنك", "تدوير/تشغيل", "M23", "CRK+", None, ["00190"], [], ["SRC_BOSCH_EDC17CV42"], "REFERENCE_ONLY"),
            _epin("pin_e17_m23", "ecu_edc17cv42", "conn_edc17_eng", "M23", 1, 1, "مرجع حساس الكرنك Crank - (مرجعي)", "Crankshaft Return -", "Return", "GROUND", "مرجع تفاضلي", "تدوير/تشغيل", "M22", "CRK-", None, ["00190"], [], ["SRC_BOSCH_EDC17CV42"], "REFERENCE_ONLY"),
            _epin("pin_e17_m34", "ecu_edc17cv42", "conn_edc17_eng", "M34", 1, 2, "تحكم/اتصال مشغل التيربو المتغير VGT (مرجعي)", "VGT Actuator CAN/PWM", "CAN / PWM", "BIDIRECTIONAL", "حزم تحكم VGT", "الكونتاك ON", "Terminal 31", "VGT", None, ["00102", "03088"], [], ["SRC_BOSCH_EDC17CV42"], "REFERENCE_ONLY"),
            _epin("pin_e17_m45", "ecu_edc17cv42", "conn_edc17_eng", "M45", 1, 3, "إشارة حساس الضغط التفاضلي DPF ΔP (مرجعي)", "DPF Differential Pressure Signal", "0.5–4.5V", "INPUT", "0.5V متوقف | 0.6–1.0V سلو", "الكونتاك ON", "SGND", "DPF-DP", None, ["04094"], [], ["SRC_BOSCH_EDC17CV42"], "REFERENCE_ONLY"),
        ],
        "sourceRefs": ["SRC_BOSCH_EDC17CV42"],
        "verificationStatus": "REFERENCE_ONLY",
    }

    # 6. PTM Connector X1 (2x4 = 8 pins)
    conn_ptm_x1 = {
        "id": "conn_ptm_x1",
        "moduleVariantId": "ecu_ptm",
        "name": "PTM X1 — فيشة التغذية وشبكات T-CAN / I-CAN / LIN",
        "roleAr": "بديل FFR في TGS/TGX الأحدث: بوابة مجموعة الحركة وخط LIN لمفاتيح المقود",
        "pinCount": 42,
        "rows": 2,
        "cols": 4,
        "defaultView": "MATING_FACE",
        "lockOrientationAr": "فيشة وحدة PTM خلف التابلوه في جهة الراكب",
        "numberingNoteAr": "أطراف مرجعية لوظائف PTM الرئيسية — راجع مخطط الشاصي VIN قبل أي حقن أو قياس.",
        "pins": [
            _epin("pin_ptm_1", "ecu_ptm", "conn_ptm_x1", "P1/1", 0, 0, "تغذية دائمة Terminal 30 (+24V — مرجعي)", "Terminal 30 +24V", "24V Power", "POWER", "24.0 – 28.4 V", "OFF/ON", "Terminal 31", "30000", "فيوز PTM", ["03063"], [], ["SRC_MAN_PORTAL"], "REFERENCE_ONLY"),
            _epin("pin_ptm_2", "ecu_ptm", "conn_ptm_x1", "P1/2", 0, 1, "إشارة الكونتاك Terminal 15 (+24V — مرجعي)", "Terminal 15 Wake-up", "24V Switched", "INPUT", "0V OFF | 24V ON", "تبديل الكونتاك", "Terminal 31", "15000", "فيوز KL15", ["03063"], [], ["SRC_MAN_PORTAL"], "REFERENCE_ONLY"),
            _epin("pin_ptm_3", "ecu_ptm", "conn_ptm_x1", "P1/3", 0, 2, "أرضي الوحدة Terminal 31 (خط 31000 — مرجعي)", "Ground 31", "Ground", "GROUND", "هبوط جهد < 0.2 V", "الكونتاك ON", "سالب البطارية", "31000", None, [], [], ["SRC_MAN_PORTAL"], "REFERENCE_ONLY"),
            _epin("pin_ptm_4", "ecu_ptm", "conn_ptm_x1", "P1/4", 0, 3, "خط اتصال LIN لمفاتيح عمود القيادة والمقود", "Steering Column LIN Bus", "LIN Bus", "BIDIRECTIONAL", "9 – 22 V نبضي", "الكونتاك ON", "Terminal 31", "LIN1", None, [], ["توقف أزرار المقود يشير لقطع خط LIN أو قصره."], ["SRC_MAN_PORTAL"], "REFERENCE_ONLY"),
            _epin("pin_ptm_5", "ecu_ptm", "conn_ptm_x1", "P1/5", 1, 0, "شبكة نقل الحركة T-CAN High (EDC17/TCU/EBS)", "Powertrain T-CAN High", "CAN-H", "BIDIRECTIONAL", "2.5–3.5V | 60Ω بدون بطارية", "فصل البطارية للأوم", "Terminal 31", "T-CAN-H", None, ["03063"], [], ["SRC_ISO_11898"], "REFERENCE_ONLY"),
            _epin("pin_ptm_6", "ecu_ptm", "conn_ptm_x1", "P1/6", 1, 1, "شبكة نقل الحركة T-CAN Low (EDC17/TCU/EBS)", "Powertrain T-CAN Low", "CAN-L", "BIDIRECTIONAL", "1.5–2.5V | 60Ω بدون بطارية", "فصل البطارية للأوم", "Terminal 31", "T-CAN-L", None, ["03063"], [], ["SRC_ISO_11898"], "REFERENCE_ONLY"),
            _epin("pin_ptm_7", "ecu_ptm", "conn_ptm_x1", "P1/7", 1, 2, "شبكة العدادات I-CAN High (ZBR2 / INST)", "Instrumentation I-CAN High", "CAN-H", "BIDIRECTIONAL", "2.5–3.5V", "الكونتاك ON", "Terminal 31", "I-CAN-H", None, ["03063"], [], ["SRC_MAN_PORTAL"], "REFERENCE_ONLY"),
            _epin("pin_ptm_8", "ecu_ptm", "conn_ptm_x1", "P1/8", 1, 3, "شبكة العدادات I-CAN Low (ZBR2 / INST)", "Instrumentation I-CAN Low", "CAN-L", "BIDIRECTIONAL", "1.5–2.5V", "الكونتاك ON", "Terminal 31", "I-CAN-L", None, ["03063"], [], ["SRC_MAN_PORTAL"], "REFERENCE_ONLY"),
        ],
        "sourceRefs": ["SRC_MAN_PORTAL"],
        "verificationStatus": "REFERENCE_ONLY",
    }

    # 7. Enrich ZBR2 (A302) Main Connector (2x4 = 8 pins)
    if "conn_zbr2_main" in by_conn:
        c = by_conn["conn_zbr2_main"]
        c["rows"] = 2
        c["cols"] = 4
        for p in c["pins"]:
            if p["id"] == "pin_zbr2_t30":
                p["pinNumber"], p["row"], p["col"] = "A302/1", 0, 0
            elif p["id"] == "pin_zbr2_missing":
                p["pinNumber"], p["row"], p["col"] = "X1-?", 1, 3
        c["pins"].extend([
            _epin("pin_zbr2_t15", "ecu_zbr2", "conn_zbr2_main", "A302/2", 0, 1, "دخل الكونتاك Terminal 15 (بث الحالة على T-CAN)", "ZBR2 Terminal 15 Input", "24V Switched", "INPUT", "0V OFF | 24V ON", "تبديل الكونتاك", "Terminal 31", "15000", "فيوز ZBR2", ["03063"], [], ["SRC_MAN_PORTAL"], "REFERENCE_ONLY"),
            _epin("pin_zbr2_t31", "ecu_zbr2", "conn_zbr2_main", "A302/3", 0, 2, "أرضي الكمبيوتر المركزي Terminal 31 (خط 31000)", "ZBR2 Ground 31", "Ground", "GROUND", "هبوط جهد < 0.2 V", "الكونتاك ON", "سالب البطارية", "31000", None, [], [], ["SRC_MAN_PORTAL"], "REFERENCE_ONLY"),
            _epin("pin_zbr2_tcanh", "ecu_zbr2", "conn_zbr2_main", "A302/4", 0, 3, "شبكة T-CAN High (بث حالات الطاقة مع FFR/EDC)", "ZBR2 T-CAN High", "CAN-H", "BIDIRECTIONAL", "2.5–3.5V | 60Ω بدون بطارية", "فصل البطارية للأوم", "Terminal 31", "T-CAN-H", None, ["03063"], [], ["SRC_ISO_11898"], "REFERENCE_ONLY"),
            _epin("pin_zbr2_tcanl", "ecu_zbr2", "conn_zbr2_main", "A302/5", 1, 0, "شبكة T-CAN Low", "ZBR2 T-CAN Low", "CAN-L", "BIDIRECTIONAL", "1.5–2.5V | 60Ω بدون بطارية", "فصل البطارية للأوم", "Terminal 31", "T-CAN-L", None, ["03063"], [], ["SRC_ISO_11898"], "REFERENCE_ONLY"),
            _epin("pin_zbr2_ican", "ecu_zbr2", "conn_zbr2_main", "A302/6", 1, 1, "شبكة العدادات I-CAN (عرض الإنذارات والضغوط)", "I-CAN to Instrument Cluster", "CAN", "BIDIRECTIONAL", "حزم عرض العدادات", "الكونتاك ON", "Terminal 31", "I-CAN", None, [], [], ["SRC_MAN_PORTAL"], "REFERENCE_ONLY"),
            _epin("pin_zbr2_sens", "ecu_zbr2", "conn_zbr2_main", "A302/7", 1, 2, "مداخل حساسات ضغط الهواء ومستوى المياه والحرارة الخارجية", "Air Press / Coolant Level / Ambient Temp", "Analog/Switch", "INPUT", "0.5–4.5V / 5V Pull-up", "الكونتاك ON", "A302/3", "SENS-ZBR", None, ["00171", "00046", "00111"], [], ["SRC_MAN_PORTAL"], "REFERENCE_ONLY"),
        ])

    # 8. EBS5 Connector X1 (2x4 = 8 pins)
    conn_ebs5_x1 = {
        "id": "conn_ebs5_x1",
        "moduleVariantId": "ecu_ebs5",
        "name": "EBS5 X1 — فيشة تغذية الصمامات وT-CAN وBrake CAN والمقطورة",
        "roleAr": "التحكم بضغط الفرامل، معدّلات المحاور، ومقبس المقطورة ISO 11992 (نظام سلامة حرج)",
        "pinCount": 36,
        "rows": 2,
        "cols": 4,
        "defaultView": "MATING_FACE",
        "lockOrientationAr": "فيشة وحدة الفرامل WABCO EBS5 داخل حجرة الإلكترونيات",
        "numberingNoteAr": "نظام سلامة حرج — يُمنع حقن أي جهد خارجي؛ الأطراف مرجعية لحين مطابقة مخطط VIN.",
        "pins": [
            _epin("pin_ebs_1", "ecu_ebs5", "conn_ebs5_x1", "E1/1", 0, 0, "تغذية دائمة Terminal 30 لصمامات الفرامل (+24V)", "EBS Valve Power +30", "24V High-Current", "POWER", "24.0 – 28.4 V", "OFF/ON", "Terminal 31", "30-EBS", "فيوز EBS Power", ["03200"], [], ["SRC_WABCO_EBS_ECAS"], "REFERENCE_ONLY"),
            _epin("pin_ebs_2", "ecu_ebs5", "conn_ebs5_x1", "E1/2", 0, 1, "تغذية المعالج Terminal 15 (الكونتاك)", "EBS Logic Ignition +15", "24V Switched", "INPUT", "0V OFF | 24V ON", "تبديل الكونتاك", "Terminal 31", "15-EBS", "فيوز EBS KL15", [], [], ["SRC_WABCO_EBS_ECAS"], "REFERENCE_ONLY"),
            _epin("pin_ebs_3", "ecu_ebs5", "conn_ebs5_x1", "E1/3", 0, 2, "أرضي السلامة Terminal 31", "EBS Safety Ground 31", "Ground", "GROUND", "هبوط جهد < 0.2 V", "الكونتاك ON", "سالب البطارية", "31-EBS", None, [], [], ["SRC_WABCO_EBS_ECAS"], "REFERENCE_ONLY"),
            _epin("pin_ebs_4", "ecu_ebs5", "conn_ebs5_x1", "E1/4", 0, 3, "شبكة T-CAN High (مع FFR/EDC/ECAS)", "T-CAN High", "CAN-H", "BIDIRECTIONAL", "2.5–3.5V | 60Ω بدون بطارية", "فصل البطارية للأوم", "Terminal 31", "T-CAN-H", None, ["03200", "03063"], [], ["SRC_WABCO_EBS_ECAS"], "REFERENCE_ONLY"),
            _epin("pin_ebs_5", "ecu_ebs5", "conn_ebs5_x1", "E1/5", 1, 0, "شبكة T-CAN Low", "T-CAN Low", "CAN-L", "BIDIRECTIONAL", "1.5–2.5V | 60Ω بدون بطارية", "فصل البطارية للأوم", "Terminal 31", "T-CAN-L", None, ["03200"], [], ["SRC_WABCO_EBS_ECAS"], "REFERENCE_ONLY"),
            _epin("pin_ebs_6", "ecu_ebs5", "conn_ebs5_x1", "E1/6", 1, 1, "شبكة Brake CAN لمعدّلات المحاور وحساسات ESP", "Axle Modulator Brake CAN", "Private CAN", "BIDIRECTIONAL", "حزم Brake CAN (60Ω بدون بطارية)", "فصل البطارية للأوم", "Terminal 31", "BRK-CAN", None, ["00789", "00790"], [], ["SRC_WABCO_EBS_ECAS"], "REFERENCE_ONLY"),
            _epin("pin_ebs_7", "ecu_ebs5", "conn_ebs5_x1", "E1/7", 1, 2, "شبكة فرامل المقطورة ISO 11992 (مقبس ABS 7-Pin)", "Trailer CAN ISO 11992", "ISO 11992", "BIDIRECTIONAL", "إشارة تفاضلية 24V ISO 11992", "عند وصل المقطورة", "Terminal 31", "TRL-CAN", None, ["03200"], [], ["SRC_WABCO_EBS_ECAS"], "REFERENCE_ONLY"),
            _epin("pin_ebs_8", "ecu_ebs5", "conn_ebs5_x1", "E1/8", 1, 3, "مداخل دواسة الفرامل الإلكترونية (PWM1/PWM2)", "Foot Brake Module Inputs", "Dual PWM", "INPUT", "قناتان متعاكستان من دواسة EBS", "الكونتاك ON", "E1/3", "FBM-SIG", None, ["03200"], [], ["SRC_WABCO_EBS_ECAS"], "REFERENCE_ONLY"),
        ],
        "sourceRefs": ["SRC_WABCO_EBS_ECAS"],
        "verificationStatus": "REFERENCE_ONLY",
    }

    # 9. ECAS Connector X1 (2x3 = 6 pins)
    conn_ecas_x1 = {
        "id": "conn_ecas_x1",
        "moduleVariantId": "ecu_ecas",
        "name": "ECAS X1 — فيشة وحدة التعليق الهوائي وحساسات الارتفاع",
        "roleAr": "التغذية، حساسات ارتفاع المحاور B129، ومخارج كتلة صمامات الوسائد الهوائية",
        "pinCount": 25,
        "rows": 2,
        "cols": 3,
        "defaultView": "MATING_FACE",
        "lockOrientationAr": "فيشة وحدة WABCO ECAS داخل الكابينة",
        "numberingNoteAr": "ثبت الشاصي بدعامات ميكانيكية قبل اختبار تفريغ أو رفع البوالين.",
        "pins": [
            _epin("pin_ecas_1", "ecu_ecas", "conn_ecas_x1", "C1/1", 0, 0, "تغذية دائمة Terminal 30 (+24V)", "ECAS +30 Supply", "24V Power", "POWER", "24.0 – 28.4 V", "OFF/ON", "Terminal 31", "30-ECAS", "فيوز ECAS", ["03100"], [], ["SRC_WABCO_EBS_ECAS"], "REFERENCE_ONLY"),
            _epin("pin_ecas_2", "ecu_ecas", "conn_ecas_x1", "C1/2", 0, 1, "تغذية الكونتاك Terminal 15 (+24V)", "ECAS +15 Ignition", "24V Switched", "INPUT", "0V OFF | 24V ON", "تبديل الكونتاك", "Terminal 31", "15-ECAS", None, [], [], ["SRC_WABCO_EBS_ECAS"], "REFERENCE_ONLY"),
            _epin("pin_ecas_3", "ecu_ecas", "conn_ecas_x1", "C1/3", 0, 2, "أرضي الوحدة Terminal 31", "ECAS Ground 31", "Ground", "GROUND", "هبوط جهد < 0.2 V", "الكونتاك ON", "سالب البطارية", "31-ECAS", None, [], [], ["SRC_WABCO_EBS_ECAS"], "REFERENCE_ONLY"),
            _epin("pin_ecas_4", "ecu_ecas", "conn_ecas_x1", "C1/4", 1, 0, "شبكة T-CAN (اتصال مع EBS5 و ZBR2)", "ECAS T-CAN H/L", "CAN", "BIDIRECTIONAL", "60Ω بدون بطارية", "فصل البطارية", "Terminal 31", "T-CAN", None, ["03200"], [], ["SRC_WABCO_EBS_ECAS"], "REFERENCE_ONLY"),
            _epin("pin_ecas_5", "ecu_ecas", "conn_ecas_x1", "C1/5", 1, 1, "دخل حساس ارتفاع المحور الخلفي B129 (~120Ω)", "Rear Axle Height Sensor B129", "Inductive", "INPUT", "مقاومة الملف ~100–140Ω (مفصول)", "فصل الفيشة للأوم", "C1/3", "HGT-R", None, ["03100"], ["افحص الذراع الميكانيكي ومقاومة الملف (100–140Ω)."], ["SRC_WABCO_EBS_ECAS"], "VERIFIED_SUPPLIER"),
            _epin("pin_ecas_6", "ecu_ecas", "conn_ecas_x1", "C1/6", 1, 2, "مخارج تحكم كتلة صمامات الوسائد (رفع/خفض)", "Solenoid Valve Block Outputs", "24V Switched", "OUTPUT", "24V عند تفعيل النفخ أو التفريغ", "أمر رفع/خفض", "C1/3", "VALVES", None, ["03100"], [], ["SRC_WABCO_EBS_ECAS"], "REFERENCE_ONLY"),
        ],
        "sourceRefs": ["SRC_WABCO_EBS_ECAS"],
        "verificationStatus": "REFERENCE_ONLY",
    }

    # 10. TCU ZF AS-Tronic Connector X1 (2x3 = 6 pins)
    conn_tcu_x1 = {
        "id": "conn_tcu_x1",
        "moduleVariantId": "ecu_tcu",
        "name": "TCU / GS X1 — فيشة قير ZF AS-Tronic / TipMatic (18 Pin)",
        "roleAr": "التغذية الثقيلة +30/+15، الأرضي 31، شبكة T-CAN، ومشغل الدبرياج",
        "pinCount": 18,
        "rows": 2,
        "cols": 3,
        "defaultView": "MATING_FACE",
        "lockOrientationAr": "الفيشة الدائرية/المستطيلة أعلى ميكاترونيك قير ZF",
        "numberingNoteAr": "تلف أسلاك التغذية أعلى القير بسبب الحرارة والاهتزاز سبب شائع جداً لعدم التعشيق.",
        "pins": [
            _epin("pin_tcu_1", "ecu_tcu", "conn_tcu_x1", "T1/1", 0, 0, "تغذية دائمة Terminal 30 (تيار عالٍ للصمامات +24V)", "TCU +30 High-Current", "24V Power", "POWER", "24.0 – 28.4 V تحت الحمل", "الكونتاك ON", "T1/3", "30-TCU", "فيوز TCU", ["03190"], ["افحص الجهد تحت الحمل (لمبة 21W) لاكتشاف سلك متآكل فوق القير."], ["SRC_MAN_WORKSHOP_REF"], "REFERENCE_ONLY"),
            _epin("pin_tcu_2", "ecu_tcu", "conn_tcu_x1", "T1/2", 0, 1, "تغذية الكونتاك Terminal 15 (+24V Wake-up)", "TCU +15 Ignition", "24V Switched", "INPUT", "0V OFF | 24V ON", "تبديل الكونتاك", "T1/3", "15-TCU", "فيوز TCU KL15", ["03063"], [], ["SRC_MAN_WORKSHOP_REF"], "REFERENCE_ONLY"),
            _epin("pin_tcu_3", "ecu_tcu", "conn_tcu_x1", "T1/3", 0, 2, "أرضي القير الثقيل Terminal 31", "TCU Heavy Ground 31", "Ground", "GROUND", "هبوط جهد < 0.2 V", "الكونتاك ON", "سالب البطارية", "31-TCU", None, ["03190"], [], ["SRC_MAN_WORKSHOP_REF"], "REFERENCE_ONLY"),
            _epin("pin_tcu_4", "ecu_tcu", "conn_tcu_x1", "T1/4", 1, 0, "شبكة نقل الحركة T-CAN High (مع FFR/EDC)", "TCU T-CAN High", "CAN-H", "BIDIRECTIONAL", "2.5–3.5V | 60Ω بدون بطارية", "فصل البطارية", "Terminal 31", "T-CAN-H", None, ["03063"], [], ["SRC_ISO_11898"], "REFERENCE_ONLY"),
            _epin("pin_tcu_5", "ecu_tcu", "conn_tcu_x1", "T1/5", 1, 1, "شبكة نقل الحركة T-CAN Low", "TCU T-CAN Low", "CAN-L", "BIDIRECTIONAL", "1.5–2.5V | 60Ω بدون بطارية", "فصل البطارية", "Terminal 31", "T-CAN-L", None, ["03063"], [], ["SRC_ISO_11898"], "REFERENCE_ONLY"),
            _epin("pin_tcu_6", "ecu_tcu", "conn_tcu_x1", "T1/6", 1, 2, "تحكم وحساس مشغل الدبرياج ConAct (4 صمامات + حساس شوط)", "Clutch Actuator Control & Travel", "24V / 5V", "BIDIRECTIONAL", "مراقبة الشوط في Live Data", "تعليم الدبرياج", "T1/3", "CLUTCH", None, ["03192"], [], ["SRC_MAN_WORKSHOP_REF"], "REFERENCE_ONLY"),
        ],
        "sourceRefs": ["SRC_MAN_WORKSHOP_REF"],
        "verificationStatus": "REFERENCE_ONLY",
    }

    # 11. SCR / DCU Denoxtronic Connector X1 (2x3 = 6 pins)
    conn_scr_x1 = {
        "id": "conn_scr_x1",
        "moduleVariantId": "ecu_scr",
        "name": "SCR / DCU X1 — فيشة مضخة Denoxtronic 2.2 وExhaust CAN",
        "roleAr": "تغذية دورة التفريغ +30، Exhaust CAN المرتبط بطرف EDC B25، وبخاخ اليوريا",
        "pinCount": 12,
        "rows": 2,
        "cols": 3,
        "defaultView": "MATING_FACE",
        "lockOrientationAr": "فيشة وحدة/مضخة AdBlue Bosch Denoxtronic 2.2 على الشاصي",
        "numberingNoteAr": "انتظر 3 دقائق بعد إطفاء المحرك قبل فصل البطارية لإتمام تفريغ اليوريا.",
        "pins": [
            _epin("pin_scr_1", "ecu_scr", "conn_scr_x1", "S1/1", 0, 0, "تغذية دائمة Terminal 30 (ضرورية لدورة التفريغ بعد الإطفاء)", "SCR +30 After-Run Supply", "24V Power", "POWER", "24.0 – 28.4 V", "OFF/ON", "Terminal 31", "30-SCR", "فيوز SCR", ["04094"], [], ["SRC_BOSCH_EDC17CV42"], "REFERENCE_ONLY"),
            _epin("pin_scr_2", "ecu_scr", "conn_scr_x1", "S1/2", 0, 1, "إشارة الكونتاك Terminal 15 (+24V)", "SCR +15 Wake-up", "24V Switched", "INPUT", "0V OFF | 24V ON", "تبديل الكونتاك", "Terminal 31", "15-SCR", None, [], [], ["SRC_BOSCH_EDC17CV42"], "REFERENCE_ONLY"),
            _epin("pin_scr_3", "ecu_scr", "conn_scr_x1", "S1/3", 0, 2, "أرضي الوحدة Terminal 31", "SCR Ground 31", "Ground", "GROUND", "هبوط جهد < 0.2 V", "الكونتاك ON", "سالب البطارية", "31-SCR", None, [], [], ["SRC_BOSCH_EDC17CV42"], "REFERENCE_ONLY"),
            _epin("pin_scr_4", "ecu_scr", "conn_scr_x1", "S1/4", 1, 0, "شبكة Exhaust CAN High (تتصل بـ EDC7 B25 وحساسات NOx)", "Exhaust CAN High (to EDC B25)", "CAN-H", "BIDIRECTIONAL", "2.5–3.5V | 60Ω بدون بطارية", "فصل البطارية للأوم", "Terminal 31", "EXH-CAN-H", None, ["04094", "05246"], ["تحقق من الاستمرارية مع الطرف B25 في EDC7C32."], ["SRC_BOSCH_EDC7C32"], "VERIFIED_SUPPLIER"),
            _epin("pin_scr_5", "ecu_scr", "conn_scr_x1", "S1/5", 1, 1, "شبكة Exhaust CAN Low (مع حساسات NOx)", "Exhaust CAN Low", "CAN-L", "BIDIRECTIONAL", "1.5–2.5V | 60Ω بدون بطارية", "فصل البطارية للأوم", "Terminal 31", "EXH-CAN-L", None, ["04094", "05246"], [], ["SRC_BOSCH_EDC17CV42"], "REFERENCE_ONLY"),
            _epin("pin_scr_6", "ecu_scr", "conn_scr_x1", "S1/6", 1, 2, "تحكم بخاخ حقن اليوريا Dosing Module (PWM)", "AdBlue Dosing Valve PWM", "24V PWM", "OUTPUT", "مقاومة ملف البخاخ ~11–14Ω (مفصول)", "فصل الفيشة للأوم", "S1/3", "DOSING", None, ["04094"], ["افحص تبلور اليوريا حول فوهة البخاخ ومقاومة ملفه."], ["SRC_BOSCH_EDC17CV42"], "REFERENCE_ONLY"),
        ],
        "sourceRefs": ["SRC_BOSCH_EDC17CV42"],
        "verificationStatus": "REFERENCE_ONLY",
    }

    connectors.extend([
        conn_edc7_c,
        conn_ffr_x2,
        conn_edc17_veh,
        conn_edc17_eng,
        conn_ptm_x1,
        conn_ebs5_x1,
        conn_ecas_x1,
        conn_tcu_x1,
        conn_scr_x1,
    ])

    # Update control_units connectorIds so every major ECU displays its connectors immediately
    unit_conn_map = {
        "ecu_edc7c32": ["conn_edc7_a", "conn_edc7_b", "conn_edc7_c"],
        "ecu_edc17cv42": ["conn_edc17_veh", "conn_edc17_eng"],
        "ecu_ffr": ["conn_ffr_x1", "conn_ffr_x2"],
        "ecu_ptm": ["conn_ptm_x1"],
        "ecu_zbr2": ["conn_zbr2_main"],
        "ecu_ebs5": ["conn_ebs5_x1"],
        "ecu_ecas": ["conn_ecas_x1"],
        "ecu_tcu": ["conn_tcu_x1"],
        "ecu_scr": ["conn_scr_x1"],
    }
    for u in control_units:
        if u["id"] in unit_conn_map:
            u["connectorIds"] = unit_conn_map[u["id"]]

    return control_units, connectors


def extra_wiring_diagrams():
    return [
        {
            "id": "diag_edc7_pinout_sensors",
            "titleAr": "مخطط ربط أطراف EDC7C32 مع الحساسات والمشغلات (أرقام البنات)",
            "titleEn": "Bosch EDC7C32 Pin-to-Sensor & Actuator Map",
            "categoryAr": "عقل المحرك EDC7C32",
            "applicableGenerations": ["TGA", "TGX", "TGS", "TGM", "TGL"],
            "applicableEngines": ["D2066", "D2676", "D0836"],
            "isRedrawnFunctionalDiagram": True,
            "diagramDisclaimerAr": "مخطط وظيفي بأرقام البنات الموثقة (A01..A15, B25, B36) والأطراف المرجعية للحساسات (تحقق من مخطط VIN لأرقام أطراف الحساسات الدقيقة).",
            "nodes": [
                {"id": "ed_ecu", "code": "A435 EDC7", "labelAr": "وحدة EDC7C32 (A/B/C)", "labelEn": "Bosch EDC7C32", "type": "MODULE", "xNorm": 0.50, "yNorm": 0.50, "linkedEntityId": "ecu_edc7c32", "detailsAr": "Conn A: +30(A01/07/12/13) GND(A03/09/14/15) | Conn B: B36 KL15, B25 EXH-CAN", "verificationStatus": "VERIFIED_SUPPLIER"},
                {"id": "ed_k171", "code": "K171 +30", "labelAr": "ريليه EDC الرئيسي", "labelEn": "Main Relay K171", "type": "RELAY", "xNorm": 0.14, "yNorm": 0.18, "linkedEntityId": None, "detailsAr": "يغذي A01, A07, A12, A13 بجهد +24V عبر سلك 30009", "verificationStatus": "VERIFIED_SUPPLIER"},
                {"id": "ed_kl15", "code": "KL15", "labelAr": "إشارة الكونتاك +15", "labelEn": "Ignition KL15", "type": "FUSE", "xNorm": 0.14, "yNorm": 0.50, "linkedEntityId": None, "detailsAr": "إيقاظ وحدة EDC7C32 على الطرف الموثق B36", "verificationStatus": "VERIFIED_SUPPLIER"},
                {"id": "ed_gnd", "code": "31000", "labelAr": "الأرضي المركزي 31", "labelEn": "Ground 31000", "type": "GROUND", "xNorm": 0.14, "yNorm": 0.82, "linkedEntityId": None, "detailsAr": "متصل بـ A03, A09, A14, A15 (هبوط جهد < 0.2V)", "verificationStatus": "VERIFIED_SUPPLIER"},
                {"id": "ed_rail", "code": "B487 Rail", "labelAr": "حساس ضغط المسطرة", "labelEn": "Rail Pressure", "type": "SENSOR", "xNorm": 0.86, "yNorm": 0.16, "linkedEntityId": "sens_rail_pressure", "detailsAr": "Pin3: 5V (A25) | Pin1: GND (A26) | Pin2: Sig (B28 مرجعي)", "verificationStatus": "VERIFIED_SUPPLIER"},
                {"id": "ed_mprop", "code": "Y332 MProp", "labelAr": "وحدة معايرة MProp", "labelEn": "MProp / ZME", "type": "SENSOR", "xNorm": 0.86, "yNorm": 0.39, "linkedEntityId": "sens_mprop_feedback", "detailsAr": "تحكم PWM ~200Hz عبر A16 (مرجعي) — مقاومة الملف 2.6–3.5Ω", "verificationStatus": "VERIFIED_SUPPLIER"},
                {"id": "ed_crk", "code": "B488 CRK", "labelAr": "حساس الكرنك والكامات", "labelEn": "Crank & Cam", "type": "SENSOR", "xNorm": 0.86, "yNorm": 0.62, "linkedEntityId": "sens_crank_rpm", "detailsAr": "إشارة AC حثية على B05/B06 والكامات B11 (مرجعي)", "verificationStatus": "REFERENCE_ONLY"},
                {"id": "ed_inj", "code": "C01–C12", "labelAr": "بخاخات Bank 1 & 2", "labelEn": "Injectors 1–6", "type": "MODULE", "xNorm": 0.86, "yNorm": 0.85, "linkedEntityId": "ecu_edc7c32", "detailsAr": "فيشة Connector C عالية الجهد (48–80V نبضي)", "verificationStatus": "REFERENCE_ONLY"},
            ],
            "edges": [
                {"id": "eed_1", "fromNodeId": "ed_k171", "toNodeId": "ed_ecu", "wireNumber": "30009", "wireColorLabelAr": "أحمر توضيحي (+24V)", "illustrativeColorHex": "#EF4444", "isActualHarnessColorVerified": False, "signalTypeAr": "+24V Terminal 30", "circuitGroupId": "EDC_POWER", "fromPinLabel": "K171/87", "toPinLabel": "A01,A07,A12,A13", "verificationStatus": "VERIFIED_SUPPLIER", "sourceRefs": ["SRC_BOSCH_EDC7C32"]},
                {"id": "eed_2", "fromNodeId": "ed_kl15", "toNodeId": "ed_ecu", "wireNumber": "15000", "wireColorLabelAr": "برتقالي توضيحي (+15)", "illustrativeColorHex": "#F59E0B", "isActualHarnessColorVerified": False, "signalTypeAr": "KL15 Ignition Wake-up", "circuitGroupId": "EDC_KL15", "fromPinLabel": "KL15", "toPinLabel": "B36", "verificationStatus": "VERIFIED_SUPPLIER", "sourceRefs": ["SRC_BOSCH_EDC7C32"]},
                {"id": "eed_3", "fromNodeId": "ed_gnd", "toNodeId": "ed_ecu", "wireNumber": "31000", "wireColorLabelAr": "رمادي توضيحي (أرضي)", "illustrativeColorHex": "#94A3B8", "isActualHarnessColorVerified": False, "signalTypeAr": "Power Ground 31", "circuitGroupId": "EDC_GND", "fromPinLabel": "31000", "toPinLabel": "A03,A09,A14,A15", "verificationStatus": "VERIFIED_SUPPLIER", "sourceRefs": ["SRC_BOSCH_EDC7C32"]},
                {"id": "eed_4", "fromNodeId": "ed_ecu", "toNodeId": "ed_rail", "wireNumber": "5V/SIG", "wireColorLabelAr": "تيل توضيحي (حساس)", "illustrativeColorHex": "#14B8A6", "isActualHarnessColorVerified": False, "signalTypeAr": "5V Ref + Analog Signal (0.5–4.5V)", "circuitGroupId": "RAIL_SENS", "fromPinLabel": "A25/A26/B28", "toPinLabel": "Pin 3/1/2", "verificationStatus": "REFERENCE_ONLY", "sourceRefs": ["SRC_BOSCH_EDC7C32"]},
                {"id": "eed_5", "fromNodeId": "ed_ecu", "toNodeId": "ed_mprop", "wireNumber": "PWM", "wireColorLabelAr": "أزرق توضيحي (PWM)", "illustrativeColorHex": "#38BDF8", "isActualHarnessColorVerified": False, "signalTypeAr": "24V PWM Metering Valve", "circuitGroupId": "MPROP_CTRL", "fromPinLabel": "A16 (Ref)", "toPinLabel": "Pin 1/2", "verificationStatus": "REFERENCE_ONLY", "sourceRefs": ["SRC_BOSCH_EDC7C32"]},
                {"id": "eed_6", "fromNodeId": "ed_ecu", "toNodeId": "ed_crk", "wireNumber": "AC-RPM", "wireColorLabelAr": "أخضر توضيحي (RPM)", "illustrativeColorHex": "#22C55E", "isActualHarnessColorVerified": False, "signalTypeAr": "Inductive AC Crank + Cam", "circuitGroupId": "TIMING_RPM", "fromPinLabel": "B05/B06/B11", "toPinLabel": "Pin 1/2", "verificationStatus": "REFERENCE_ONLY", "sourceRefs": ["SRC_BOSCH_EDC7C32"]},
                {"id": "eed_7", "fromNodeId": "ed_ecu", "toNodeId": "ed_inj", "wireNumber": "INJ-HV", "wireColorLabelAr": "بنفسجي توضيحي (جهد عالٍ)", "illustrativeColorHex": "#A855F7", "isActualHarnessColorVerified": False, "signalTypeAr": "48–80V Injector Bank 1 & 2", "circuitGroupId": "INJECTORS", "fromPinLabel": "C01–C12", "toPinLabel": "Cyl 1–6", "verificationStatus": "REFERENCE_ONLY", "sourceRefs": ["SRC_BOSCH_EDC7C32"]},
            ],
            "sourceRefs": ["SRC_BOSCH_EDC7C32"],
            "verificationStatus": "VERIFIED_SUPPLIER",
        },
        {
            "id": "diag_ffr_edc_interconnect",
            "titleAr": "مخطط الترابط الكامل FFR (A403) ↔ EDC7C32 (A435) ↔ ZBR2 (A302) بالبنات",
            "titleEn": "FFR (A403) – EDC7C32 (A435) – ZBR2 (A302) Pin-Level Interconnect",
            "categoryAr": "بوابة FFR والمحرك",
            "applicableGenerations": ["TGA", "TGX", "TGS"],
            "applicableEngines": ["D2066", "D2676"],
            "isRedrawnFunctionalDiagram": True,
            "diagramDisclaimerAr": "مخطط ترابط وظيفي بأرقام البنات المرجعية لتشخيص أعطال انقطاع الاتصال (SPN 03063) وعدم دوران المارش أو الدعسة.",
            "nodes": [
                {"id": "fi_f371", "code": "F371", "labelAr": "فيوز FFR (+30)", "labelEn": "Fuse F371", "type": "FUSE", "xNorm": 0.14, "yNorm": 0.20, "linkedEntityId": None, "detailsAr": "تغذية +24V الدائمة لوحدة FFR", "verificationStatus": "VERIFIED_SUPPLIER"},
                {"id": "fi_ffr", "code": "A403 FFR", "labelAr": "وحدة FFR (X1/X2)", "labelEn": "FFR Vehicle Computer", "type": "MODULE", "xNorm": 0.50, "yNorm": 0.24, "linkedEntityId": "ecu_ffr", "detailsAr": "X1/1:+30 | X1/2:+15 | X1/4-5:T-CAN | X2/1-5:Pedal | X1/9:Start 50", "verificationStatus": "VERIFIED_OEM"},
                {"id": "fi_pedal", "code": "B469", "labelAr": "دعسة الوقود (6-Pin)", "labelEn": "Accelerator Pedal", "type": "SENSOR", "xNorm": 0.86, "yNorm": 0.20, "linkedEntityId": "sens_accel_pedal", "detailsAr": "قناتان PWM1/PWM2 إلى FFR X2/3 و X2/4", "verificationStatus": "REFERENCE_ONLY"},
                {"id": "fi_zbr", "code": "A302 ZBR2", "labelAr": "الكمبيوتر المركزي ZBR2", "labelEn": "ZBR2 Central Computer", "type": "MODULE", "xNorm": 0.18, "yNorm": 0.72, "linkedEntityId": "ecu_zbr2", "detailsAr": "A302/4-5: T-CAN | A302/6: I-CAN للعدادات", "verificationStatus": "VERIFIED_OEM"},
                {"id": "fi_edc", "code": "A435 EDC7", "labelAr": "عقل المحرك EDC7C32", "labelEn": "Bosch EDC7C32", "type": "MODULE", "xNorm": 0.82, "yNorm": 0.72, "linkedEntityId": "ecu_edc7c32", "detailsAr": "A37/A38: T-CAN | B36: KL15 | A01/07/12/13: +30", "verificationStatus": "VERIFIED_SUPPLIER"},
                {"id": "fi_start", "code": "M100", "labelAr": "ريليه ومارش التشغيل", "labelEn": "Starter Relay Term 50", "type": "RELAY", "xNorm": 0.50, "yNorm": 0.82, "linkedEntityId": None, "detailsAr": "يتفعل من FFR X1/9 بشرط إشارة الحياد N على X2/7", "verificationStatus": "REFERENCE_ONLY"},
            ],
            "edges": [
                {"id": "efi_1", "fromNodeId": "fi_f371", "toNodeId": "fi_ffr", "wireNumber": "30000", "wireColorLabelAr": "أحمر (+30)", "illustrativeColorHex": "#EF4444", "isActualHarnessColorVerified": False, "signalTypeAr": "+24V Terminal 30 via F371", "circuitGroupId": "FFR_PWR", "fromPinLabel": "F371", "toPinLabel": "X1/1", "verificationStatus": "VERIFIED_SUPPLIER", "sourceRefs": ["SRC_WABCO_EBS_ECAS"]},
                {"id": "efi_2", "fromNodeId": "fi_pedal", "toNodeId": "fi_ffr", "wireNumber": "PWM1/2", "wireColorLabelAr": "أزرق (دعسة)", "illustrativeColorHex": "#38BDF8", "isActualHarnessColorVerified": False, "signalTypeAr": "Dual PWM Accelerator Signal", "circuitGroupId": "PEDAL", "fromPinLabel": "Pin 3/4", "toPinLabel": "X2/3,X2/4", "verificationStatus": "REFERENCE_ONLY", "sourceRefs": ["SRC_MAN_PORTAL"]},
                {"id": "efi_3", "fromNodeId": "fi_ffr", "toNodeId": "fi_edc", "wireNumber": "T-CAN", "wireColorLabelAr": "تيل (T-CAN)", "illustrativeColorHex": "#14B8A6", "isActualHarnessColorVerified": False, "signalTypeAr": "T-CAN High/Low (60Ω)", "circuitGroupId": "T_CAN", "fromPinLabel": "X1/4,X1/5", "toPinLabel": "A37,A38", "verificationStatus": "REFERENCE_ONLY", "sourceRefs": ["SRC_ISO_11898"]},
                {"id": "efi_4", "fromNodeId": "fi_ffr", "toNodeId": "fi_zbr", "wireNumber": "M-CAN", "wireColorLabelAr": "برتقالي (M-CAN)", "illustrativeColorHex": "#F59E0B", "isActualHarnessColorVerified": False, "signalTypeAr": "M-CAN / T-CAN Gateway", "circuitGroupId": "M_CAN", "fromPinLabel": "X1/6,X1/7", "toPinLabel": "A302/4,5", "verificationStatus": "REFERENCE_ONLY", "sourceRefs": ["SRC_MAN_PORTAL"]},
                {"id": "efi_5", "fromNodeId": "fi_ffr", "toNodeId": "fi_start", "wireNumber": "50000", "wireColorLabelAr": "أخضر (مارش)", "illustrativeColorHex": "#22C55E", "isActualHarnessColorVerified": False, "signalTypeAr": "Terminal 50 Starter Enable", "circuitGroupId": "START_50", "fromPinLabel": "X1/9", "toPinLabel": "Term 50", "verificationStatus": "REFERENCE_ONLY", "sourceRefs": ["SRC_MAN_PORTAL"]},
            ],
            "sourceRefs": ["SRC_MAN_PORTAL", "SRC_BOSCH_EDC7C32"],
            "verificationStatus": "REFERENCE_ONLY",
        },
        {
            "id": "diag_tcu_drivetrain",
            "titleAr": "مخطط قير ZF AS-Tronic / TipMatic (TCU) والدبرياج وسرعة الخرج KITAS",
            "titleEn": "ZF AS-Tronic / TipMatic TCU, Clutch Actuator & KITAS Speed Map",
            "categoryAr": "القير والدبرياج",
            "applicableGenerations": ["TGA", "TGX", "TGS", "TGM", "TGL", "NTG"],
            "applicableEngines": ["D2066", "D2676", "D0836"],
            "isRedrawnFunctionalDiagram": True,
            "diagramDisclaimerAr": "مخطط وظيفي معاد الرسم لتتبع تغذية القير وشبكة T-CAN ومشغل الدبرياج ConAct.",
            "nodes": [
                {"id": "tc_pwr", "code": "F-TCU", "labelAr": "تغذية القير +30/+15", "labelEn": "TCU Power Fuses", "type": "FUSE", "xNorm": 0.14, "yNorm": 0.25, "linkedEntityId": None, "detailsAr": "تغذية عالية التيار للصمامات على T1/1 والكونتاك T1/2", "verificationStatus": "REFERENCE_ONLY"},
                {"id": "tc_tcu", "code": "A330 TCU", "labelAr": "ميكاترونيك قير ZF", "labelEn": "ZF AS-Tronic TCU", "type": "MODULE", "xNorm": 0.50, "yNorm": 0.48, "linkedEntityId": "ecu_tcu", "detailsAr": "T1/1:+30 | T1/2:+15 | T1/3:GND | T1/4-5:T-CAN", "verificationStatus": "VERIFIED_SUPPLIER"},
                {"id": "tc_ffr", "code": "FFR/PTM", "labelAr": "بوابة الحركة FFR/PTM", "labelEn": "FFR / PTM", "type": "MODULE", "xNorm": 0.16, "yNorm": 0.76, "linkedEntityId": "ecu_ffr", "detailsAr": "تبادل طلبات الغيارات وعزم المحرك عبر T-CAN", "verificationStatus": "VERIFIED_OEM"},
                {"id": "tc_cl", "code": "ConAct", "labelAr": "مشغل وحساس الدبرياج", "labelEn": "Clutch Actuator", "type": "SENSOR", "xNorm": 0.86, "yNorm": 0.26, "linkedEntityId": "sens_clutch_pos", "detailsAr": "يتصل بالطرف T1/6 (صمامات هواء + حساس شوط بالمليمتر)", "verificationStatus": "REFERENCE_ONLY"},
                {"id": "tc_kitas", "code": "KITAS", "labelAr": "حساس سرعة الخرج (4-Pin)", "labelEn": "KITAS Output Speed", "type": "SENSOR", "xNorm": 0.86, "yNorm": 0.76, "linkedEntityId": "sens_gearbox_output", "detailsAr": "تغذية ~8V من التاكوجراف + بيانات مشفرة (B1–B4)", "verificationStatus": "REFERENCE_ONLY"},
            ],
            "edges": [
                {"id": "etc_1", "fromNodeId": "tc_pwr", "toNodeId": "tc_tcu", "wireNumber": "30/15-TCU", "wireColorLabelAr": "أحمر (+24V)", "illustrativeColorHex": "#EF4444", "isActualHarnessColorVerified": False, "signalTypeAr": "+24V Power & KL15", "circuitGroupId": "TCU_PWR", "fromPinLabel": "Fuse", "toPinLabel": "T1/1,T1/2", "verificationStatus": "REFERENCE_ONLY", "sourceRefs": ["SRC_MAN_WORKSHOP_REF"]},
                {"id": "etc_2", "fromNodeId": "tc_ffr", "toNodeId": "tc_tcu", "wireNumber": "T-CAN", "wireColorLabelAr": "تيل (T-CAN)", "illustrativeColorHex": "#14B8A6", "isActualHarnessColorVerified": False, "signalTypeAr": "Powertrain T-CAN (60Ω)", "circuitGroupId": "T_CAN", "fromPinLabel": "X1/4,5", "toPinLabel": "T1/4,T1/5", "verificationStatus": "VERIFIED_SUPPLIER", "sourceRefs": ["SRC_ISO_11898"]},
                {"id": "etc_3", "fromNodeId": "tc_tcu", "toNodeId": "tc_cl", "wireNumber": "CLUTCH", "wireColorLabelAr": "برتقالي (دبرياج)", "illustrativeColorHex": "#F59E0B", "isActualHarnessColorVerified": False, "signalTypeAr": "Clutch Valve & Travel Sensor", "circuitGroupId": "CLUTCH", "fromPinLabel": "T1/6", "toPinLabel": "Pin 1–4", "verificationStatus": "REFERENCE_ONLY", "sourceRefs": ["SRC_MAN_WORKSHOP_REF"]},
                {"id": "etc_4", "fromNodeId": "tc_tcu", "toNodeId": "tc_kitas", "wireNumber": "SPEED", "wireColorLabelAr": "أزرق (سرعة)", "illustrativeColorHex": "#38BDF8", "isActualHarnessColorVerified": False, "signalTypeAr": "Vehicle Output Speed via Tacho/CAN", "circuitGroupId": "SPEED", "fromPinLabel": "T-CAN", "toPinLabel": "B1–B4", "verificationStatus": "REFERENCE_ONLY", "sourceRefs": ["SRC_MAN_WORKSHOP_REF"]},
            ],
            "sourceRefs": ["SRC_MAN_WORKSHOP_REF"],
            "verificationStatus": "REFERENCE_ONLY",
        },
    ]
