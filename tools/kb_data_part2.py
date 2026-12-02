#!/usr/bin/env python3
"""Part 2 of MAN Diagnostic Pro Knowledge Base builder (Sensors, Measurement Specs, FMI 0-31)."""

def _sensor(
    sid, ar, en, de, cat, man_pns, mfg, mfg_pns, stype, func, engines, trucks, loc,
    pin_cnt, pin_note, pins, supply, gnd, sig, wave, normal, res_ok, res_spec,
    off_v, idle_v, load_v, ecu_id, ecu_pins, wires, symptoms, codes,
    mm_steps, osc_steps, bench_steps, harness_steps, prohib, curve=None, refs=None, ver="REFERENCE_ONLY"
):
    return {
        "id": sid, "nameAr": ar, "nameEn": en, "nameDe": de, "categoryAr": cat,
        "manOemPartNumbers": man_pns, "manufacturerName": mfg, "manufacturerPartNumbers": mfg_pns,
        "sensorType": stype, "functionAr": func, "compatibleEngineIds": engines,
        "compatibleTruckIds": trucks, "locationAr": loc, "connectorPinCount": pin_cnt,
        "connectorViewNoteAr": pin_note, "pins": pins, "supplyVoltageAr": supply,
        "groundTypeAr": gnd, "signalTypeAr": sig, "expectedWaveformAr": wave,
        "normalRangeAr": normal, "resistanceCheckAllowed": res_ok, "resistanceSpecAr": res_spec,
        "engineOffValuesAr": off_v, "engineIdleValuesAr": idle_v, "underLoadValuesAr": load_v,
        "correspondingEcuModuleId": ecu_id, "correspondingEcuPinsAr": ecu_pins,
        "wireColorsAr": wires, "failureSymptomsAr": symptoms, "relatedFaultCodes": codes,
        "multimeterTestProcedureAr": mm_steps, "oscilloscopeTestProcedureAr": osc_steps,
        "benchTestProcedureAr": bench_steps, "harnessVerificationAr": harness_steps,
        "testProhibitionsAr": prohib, "calibrationCurve": curve or [],
        "assetId": None, "sourceRefs": refs or ["SRC_BOSCH_EDC7C32"], "verificationStatus": ver
    }

def build_sensors():
    d20_26 = ["eng_d2066_e4", "eng_d2066_e5", "eng_d2676_e5", "eng_d2676_e6"]
    tg_all = ["truck_tga", "truck_tgs", "truck_tgx"]
    base_sensors = [
        _sensor(
            "sens_rail_pressure", "حساس ضغط مسطرة الوقود (Rail Pressure)", "Common Rail Fuel Pressure Sensor", "Raildrucksensor",
            "نظام الوقود والحقن", ["51.27421-0163", "51.27421-0263"], "Bosch", ["0 281 002 842"],
            "ANALOG", "قياس الضغط الفعلي للوقود داخل مسطرة Common Rail وإرسال إشارة جهد دقيقة إلى EDC لضبط وحدة MProp.",
            d20_26, tg_all, "مثبت على طرف مسطرة الوقود عالية الضغط (Common Rail) بجانب المحرك",
            3, "فيشة 3 أطراف Bosch قياسية (تحقق من وجه الفيشة والرقم المحفور قبل القياس)",
            [
                {"pinNumber": "1", "functionAr": "أرضي الحساس (Sensor GND)", "functionEn": "Sensor Ground", "supplyVoltage": "0 V", "groundType": "أرضي إلكتروني من EDC", "signalType": "Ground", "ecuCorrespondingPin": "يتطلب مخطط VIN", "wireColor": None, "verificationStatus": "VERIFIED_SUPPLIER"},
                {"pinNumber": "2", "functionAr": "إشارة ضغط المسطرة (Signal Output)", "functionEn": "Pressure Signal Output", "supplyVoltage": "0.5–4.5 V", "groundType": None, "signalType": "Analog Linear", "ecuCorrespondingPin": "يتطلب مخطط VIN", "wireColor": None, "verificationStatus": "VERIFIED_SUPPLIER"},
                {"pinNumber": "3", "functionAr": "تغذية مرجعية 5V من EDC", "functionEn": "5V Reference Supply", "supplyVoltage": "5.0 V ± 0.1 V", "groundType": None, "signalType": "5V DC Ref", "ecuCorrespondingPin": "يتطلب مخطط VIN", "wireColor": None, "verificationStatus": "VERIFIED_SUPPLIER"}
            ],
            "5.0 V ± 0.1 V DC", "أرضي إلكتروني مرجعي معزول من EDC", "تماثلي خطي (0.5V إلى 4.5V)",
            "جهد مستمر يرتفع خطياً مع ارتفاع ضغط الوقود داخل المسطرة", "0.5V (ضغط صفري) حتى ~4.5V (أقصى ضغط 1800 بار)",
            False, "غير مسموح بقياس المقاومة — حساس إلكتروني نشط",
            "حوالي 0.50 V ± 0.05 V (الكونتاك ON والمحرك متوقف دون ضغط متبقٍ)",
            "حوالي 1.0 – 1.4 V (ضغط سلو ~350–450 بار حسب المحرك)",
            "حتى 3.5 – 4.2 V تحت الحمل الكامل (1400–1800 بار)",
            "ecu_edc7c32", "أطراف ADC المخصصة في Connector B (راجع مخطط VIN للرقم الدقيق)", None,
            ["صعوبة أو عدم تشغيل المحرك", "إطفاء المحرك فجأة وإضاءة لمبة التحذير الحمراء", "ضعف شديد بالعزم ودخول وضع الطوارئ (Limp Mode)"],
            ["03776", "03779"],
            ["قس جهد التغذية 5V بين الطرف 3 والطرف 1 مع فتح الكونتاك.", "قس جهد الإشارة على الطرف 2 عند توقف المحرك (يجب أن يكون قريباً من 0.5V).", "قارن قراءة الجهد مع قراءة الضغط الفعلي على جهاز الفحص أثناء التدوير (Cranking)."],
            ["راقب استقرار خط 5V وعدم وجود تموجات أو انقطاعات لحظية أثناء اهتزاز الضفيرة."],
            ["يمكن التحقق من خرج الصفر بتوصيل تغذية 5V منظمة بدقة على طاولة الفحص (يجب أن يقرأ ~0.5V عند ضغط جوي)."],
            ["افصل فيشة EDC وفيشة الحساس وتأكد من الاستمرارية (<1 Ω) وعدم وجود قصر مع الموجب أو الأرضي."],
            ["يُمنع فك الحساس والمحرك يعمل أو قبل هبوط ضغط المسطرة بالكامل!", "يُمنع قياس المقاومة أو حقن 24V على أي طرف من أطرافه."],
            [{"inputValue": 0.0, "inputUnit": "bar", "outputValue": 0.5, "outputUnit": "V"}, {"inputValue": 450.0, "inputUnit": "bar", "outputValue": 1.5, "outputUnit": "V"}, {"inputValue": 1800.0, "inputUnit": "bar", "outputValue": 4.5, "outputUnit": "V"}],
            ["SRC_BOSCH_EDC7C32", "SRC_MAN_D20_D26_SPEC"], "VERIFIED_SUPPLIER"
        ),
        _sensor(
            "sens_boost_tmap", "حساس ضغط وحرارة هواء التيربو (Boost / TMAP)", "Charge Air Pressure & Temp Sensor", "Ladedruck- und Ladelufttemperatursensor",
            "التيربو والهواء", ["51.27421-0180", "51.27421-0216", "51.27421-0261"], "Bosch", ["0 281 002 233", "0 281 006 212"],
            "ANALOG", "قياس ضغط التيربو (Boost) وحرارة هواء السحب بعد المبرد (Intercooler) لحساب كتلة الهواء وكمية الحقن.",
            d20_26, tg_all, "مثبت على مشعب السحب (Intake Manifold) بعد مبرد الهواء Intercooler",
            4, "فيشة 4 أطراف Bosch مدمجة (ضغط + حرارة NTC) — تحقق من ترقيم 1-4 على جسم الفيشة",
            [
                {"pinNumber": "1", "functionAr": "أرضي الحساس المشترك", "functionEn": "Common Ground", "supplyVoltage": "0 V", "groundType": "أرضي EDC", "signalType": "Ground", "ecuCorrespondingPin": "راجع مخطط VIN", "wireColor": None, "verificationStatus": "VERIFIED_SUPPLIER"},
                {"pinNumber": "2", "functionAr": "إشارة حرارة هواء السحب (NTC)", "functionEn": "Intake Air Temp (NTC)", "supplyVoltage": "5V Pull-up", "groundType": None, "signalType": "NTC Analog", "ecuCorrespondingPin": "راجع مخطط VIN", "wireColor": None, "verificationStatus": "VERIFIED_SUPPLIER"},
                {"pinNumber": "3", "functionAr": "تغذية 5V المرجعية", "functionEn": "5V Reference Supply", "supplyVoltage": "5.0 V ± 0.1 V", "groundType": None, "signalType": "5V DC Ref", "ecuCorrespondingPin": "راجع مخطط VIN", "wireColor": None, "verificationStatus": "VERIFIED_SUPPLIER"},
                {"pinNumber": "4", "functionAr": "إشارة ضغط التيربو (Pressure Signal)", "functionEn": "Boost Pressure Signal", "supplyVoltage": "0.5–4.5 V", "groundType": None, "signalType": "Analog Linear", "ecuCorrespondingPin": "راجع مخطط VIN", "wireColor": None, "verificationStatus": "VERIFIED_SUPPLIER"}
            ],
            "5.0 V ± 0.1 V DC", "أرضي مرجعي من EDC", "تماثلي خطي للضغط + NTC للحرارة",
            "جهد مستمر يتصاعد مع ضغط التيربو؛ وانخفاض الجهد بارتفاع الحرارة لقسم NTC",
            "الضغط الجوي عند التوقف ≈ 1.0 بار مطلق (~1.1–1.4V)؛ تحت الحمل حتى ~3.5–4.0 بار مطلق",
            True, "مسموح قياس المقاومة لقسم الحرارة (بين 1 و2 فقط بعد فصل الفيشة)، وغير مسموح لقسم الضغط",
            "يجب أن تطابق قراءة الضغط على جهاز الفحص الضغط الجوي المحيط (±50 mbar)",
            "حوالي 1.05 – 1.15 بار مطلق عند السلو", "2.2 – 3.5 بار مطلق تحت الحمل الكامل",
            "ecu_edc7c32", "راجع مخطط VIN", None,
            ["ضعف عزم المحرك وتأخر استجابة التيربو", "دخان أسود أو زيادة استهلاك الوقود", "انسداد الحساس بزيت التبخير والسخام (شائع جداً في MAN)"],
            ["00102", "00105", "03088"],
            ["افحص نظافة رأس الحساس من الزيت والسخام أولاً.", "قس تغذية 5V بين الطرف 3 والطرف 1 مع الكونتاك ON.", "قارن قراءة الضغط عند إطفاء المحرك مع حساس الضغط الجوي."],
            ["راقب استجابة جهد الطرف 4 عند التسارع المفاجئ."],
            ["يمكن اختبار قسم الضغط بمضخة يدوية مزودة بمانومتر وتغذية 5V، واختبار NTC بأومميتر."],
            ["تحقق من سلامة الضفيرة من تسرب الزيت أو تقطع الأسلاك عند اهتزاز مشعب السحب."],
            ["لا تنظف فتحة قياس الضغط بإبرة حادة أو هواء مضغوط عالٍ حتى لا يتلف الغشاء الداخلي."],
            [], ["SRC_BOSCH_EDC7C32", "SRC_MAN_D20_D26_SPEC"], "VERIFIED_SUPPLIER"
        ),
        _sensor(
            "sens_coolant_temp", "حساس حرارة مياه التبريد (ECT)", "Engine Coolant Temperature Sensor", "Kühlmitteltemperatursensor",
            "التبريد والحرارة", ["51.27421-0190"], "Bosch / MAN", ["51.27421-0190"],
            "NTC", "قياس درجة حرارة سائل تبريد المحرك لضبط كمية الحقن عند التشغيل البارد، تفعيل المروحة، وحماية المحرك من الحرارة.",
            d20_26 + ["eng_d0836", "eng_d0834", "eng_d2866", "eng_d2876"], tg_all + ["truck_tgl", "truck_tgm"],
            "على مسار خروج سائل التبريد في رأس المحرك / جسم الثرموستات",
            2, "فيشة 2 طرف (لا تتطلب قطبية في NTC القياسي، لكن التزم بالترقيم المرجعي)",
            [
                {"pinNumber": "1", "functionAr": "إشارة حرارة المياه (5V Pull-up من EDC)", "functionEn": "Coolant Temp Signal", "supplyVoltage": "5.0 V (مفصول)", "groundType": None, "signalType": "NTC Analog", "ecuCorrespondingPin": "راجع مخطط VIN", "wireColor": None, "verificationStatus": "VERIFIED_SUPPLIER"},
                {"pinNumber": "2", "functionAr": "أرضي الحساس (Sensor GND)", "functionEn": "Sensor Ground", "supplyVoltage": "0 V", "groundType": "أرضي EDC", "signalType": "Ground", "ecuCorrespondingPin": "راجع مخطط VIN", "wireColor": None, "verificationStatus": "VERIFIED_SUPPLIER"}
            ],
            "5.0 V Pull-up عبر مقاومة داخلية في EDC", "أرضي إلكتروني من EDC", "مقاومة حرارية سالبة NTC (تقل المقاومة بارتفاع الحرارة)",
            "جهد مستمر ينخفض تدريجياً مع سخونة المحرك (5.0V يعني قطع دائرة، 0V يعني قصر مع الأرضي)",
            "20°C ≈ 2200–2800 Ω (3.0–3.5V) | 60°C ≈ 800 Ω (~2.2V) | 80°C ≈ 270–380 Ω (1.0–1.3V) [منحنى NTC مرجعي عام — راجع معايرة القطعة]",
            True, "مسموح بعد فصل الفيشة تماماً (لا تقس المقاومة والفيشة متصلة!)",
            "محرك بارد (20°C): ~3.0–3.5 V", "حرارة تشغيل (80–85°C): ~1.0–1.3 V", "ارتفاع غير طبيعي (>98°C): تفعيل المروحة والتحذير",
            "ecu_edc7c32", "راجع مخطط VIN", None,
            ["صعوبة التشغيل في الجو البارد", "عمل مروحة التبريد بأقصى سرعة باستمرار", "توقف الريتاردر أو خفض عزم المحرك لحماية الحرارة"],
            ["00110"],
            ["افصل الفيشة وقس جهد التغذية Pull-up (يجب أن يكون 5.0V ± 0.1V مع الكونتاك ON).", "قس مقاومة الحساس نفسه بالأومميتر وقارنها بجدول المعايرة حسب درجة الحرارة.", "تأكد من عدم وجود 5.0V ثابتة (دائرة مفتوحة) أو 0.0V (قصر بالأرضي)."],
            ["غير مطلوب عادةً إلا عند الشك بتقطع متقطع أثناء الاهتزاز."],
            ["اغمر طرف الحساس في ماء ساخن بدرجة معروفة (مثلاً 60°C) وقس المقاومة وتحقق من تغيرها السلس."],
            ["تحقق من خلو الفيشة من الأكسدة أو زيت المحرك."],
            ["لا تفك الحساس والمحرك ساخن وتحت ضغط لتفادي الحروق الشديدة!", "يُمنع قياس المقاومة والفيشة موصلة بالعقل."],
            [{"inputValue": 20.0, "inputUnit": "°C", "outputValue": 2500.0, "outputUnit": "Ω"}, {"inputValue": 40.0, "inputUnit": "°C", "outputValue": 1100.0, "outputUnit": "Ω"}, {"inputValue": 60.0, "inputUnit": "°C", "outputValue": 800.0, "outputUnit": "Ω"}, {"inputValue": 80.0, "inputUnit": "°C", "outputValue": 325.0, "outputUnit": "Ω"}],
            ["SRC_BOSCH_EDC7C32", "SRC_MAN_WORKSHOP_REF"], "VERIFIED_SUPPLIER"
        ),
        _sensor(
            "sens_oil_pressure", "حساس ضغط زيت المحرك", "Engine Oil Pressure Sensor", "Öldrucksensor",
            "نظام التزييت", ["51.27421-0246", "51.27421-0262"], "MAN / Bosch", ["51.27421-0246", "51.27421-0262"],
            "ANALOG", "قياس ضغط زيت المحرك الفعلي وإرسال الإشارة إلى EDC ومراقبة المعقولية عند توقف المحرك وتشغيله.",
            d20_26 + ["eng_d0836"], tg_all, "على جانب كتلة المحرك قرب فلتر ومبرد الزيت",
            3, "فيشة 3 أطراف (5V / GND / Signal) — راجع رقم القطعة للتأكد من النسخة",
            [
                {"pinNumber": "1", "functionAr": "أرضي الحساس", "functionEn": "Sensor Ground", "supplyVoltage": "0 V", "groundType": "أرضي EDC", "signalType": "Ground", "ecuCorrespondingPin": "راجع مخطط VIN", "wireColor": None, "verificationStatus": "VERIFIED_SUPPLIER"},
                {"pinNumber": "2", "functionAr": "إشارة ضغط الزيت", "functionEn": "Oil Pressure Signal", "supplyVoltage": "0.5–4.5 V", "groundType": None, "signalType": "Analog", "ecuCorrespondingPin": "راجع مخطط VIN", "wireColor": None, "verificationStatus": "VERIFIED_SUPPLIER"},
                {"pinNumber": "3", "functionAr": "تغذية 5V المرجعية", "functionEn": "5V Reference", "supplyVoltage": "5.0 V", "groundType": None, "signalType": "5V DC", "ecuCorrespondingPin": "راجع مخطط VIN", "wireColor": None, "verificationStatus": "VERIFIED_SUPPLIER"}
            ],
            "5.0 V ± 0.1 V DC", "أرضي إلكتروني من EDC", "تماثلي خطي (0.5–4.5V)",
            "جهد يزداد مع ضغط الزيت؛ قراءة > 500 mbar والمحرك متوقف تسجل كود معقولية SPN 03082",
            "المحرك متوقف: 0.0 بار (~0.5V) | سلو ساخن: ~1.5–2.5 بار | دوران عالٍ: ~4.0–5.5 بار",
            False, "غير مسموح — حساس إلكتروني نشط",
            "0.0 بار (~0.5V)؛ أي قراءة أعلى من 0.5 بار تسبب كود SPN 03082",
            "1.5 – 2.8 بار حسب لزوجة وحرارة الزيت", "3.8 – 5.5 بار",
            "ecu_edc7c32", "راجع مخطط VIN", None,
            ["إنذار أحمر بانخفاض ضغط الزيت", "تسجيل كود معقولية SPN 03082 رغم سلامة المحرك", "تسرب الزيت من داخل جسم الحساس نحو الضفيرة وفيش EDC"],
            ["00100", "03082"],
            ["تحقق أولاً من عدم تسرب زيت داخل فيشة الحساس وفيشة EDC.", "قس تغذية 5V والأرضي.", "قارن القراءة الإلكترونية مع ساعة ضغط ميكانيكية مستقلة قبل تشغيل المحرك لفترات طويلة."],
            ["راقب ثبات الإشارة وعدم تذبذبها الحاد."],
            ["فحص الضغط الخارجي بمضخة هواء معايرة ومصدر 5V."],
            ["افحص ضفيرة المحرك بحثاً عن تسرب الزيت داخل العازل (Capillary oil migration)."],
            ["تحذير: لا تواصل تشغيل المحرك عند إنذار ضغط الزيت الحقيقي قبل التحقق بساعة ضغط ميكانيكية!"],
            [], ["SRC_BOSCH_EDC7C32", "SRC_MAN_WORKSHOP_REF"], "VERIFIED_SUPPLIER"
        ),
        _sensor(
            "sens_crank_rpm", "حساس دوران الكرنك (الحدافة / RPM)", "Crankshaft Speed Sensor", "Kurbelwellendrehzahlsensor",
            "التوقيت والدوران", ["51.27120-7xxx"], "Bosch / MAN", ["Bosch Inductive 2-Pin"],
            "INDUCTIVE", "قياس سرعة دوران المحرك وموضع النقطة الميتة العليا (TDC) من ترس الحدافة لتحديد توقيت الحقن.",
            d20_26 + ["eng_d0836", "eng_d2866", "eng_d2876"], tg_all, "على جرس الحدافة (Flywheel Housing) في مؤخرة المحرك",
            2, "حساس حثي 2 طرف (يوجد سلك شيلد Shield في بعض النسخ — لا تكتفِ بعدد الأطراف لتحديد النوع!)",
            [
                {"pinNumber": "1", "functionAr": "إشارة الحساس الموجبة (Signal +)", "functionEn": "Inductive Signal +", "supplyVoltage": "AC ذاتي التوليد", "groundType": None, "signalType": "AC Sine Wave", "ecuCorrespondingPin": "راجع مخطط VIN", "wireColor": None, "verificationStatus": "REFERENCE_ONLY"},
                {"pinNumber": "2", "functionAr": "إشارة الحساس السالبة (Signal -)", "functionEn": "Inductive Signal -", "supplyVoltage": "AC Return", "groundType": "مرجع تفاضلي", "signalType": "AC Sine Wave", "ecuCorrespondingPin": "راجع مخطط VIN", "wireColor": None, "verificationStatus": "REFERENCE_ONLY"}
            ],
            "لا يتطلب تغذية خارجية (يولد جهداً متردداً AC ذاتياً)", "مرجع تفاضلي مع شيلد عزل", "إشارة جيبية مترددة AC مع فجوة أسنان التزامن",
            "موجة جيبية متكررة مع فجوة مرجعية (Missing Teeth) يرتفع جهدها وترددها مع زيادة RPM",
            "المقاومة الداخلية النموذجية للنوع الحثي ≈ 750–1100 Ω (تحقق من رقم القطعة)",
            True, "مسموح قياس مقاومة الملف بين الطرفين بعد فصل الفيشة",
            "0 V AC والمحرك متوقف", "جهد AC متصاعد (عادة > 1.5V AC أثناء التدوير وأعلى عند التشغيل)", "يرتفع التردد والسعة مع RPM",
            "ecu_edc7c32", "راجع مخطط VIN", None,
            ["عدم تشغيل المحرك أو تأخر طويل في التشغيل (الاعتماد الاحتياطي على حساس الكامات)", "توقف المحرك المفاجئ وتذبذب عداد RPM", "تسجيل SPN 00190"],
            ["00190"],
            ["افصل الفيشة وقس مقاومة الملف بين الطرفين (لا توجد دائرة مفتوحة ∞ أو قصر 0Ω).", "حول الأفوميتر إلى AC V وقس الجهد أثناء تدوير المارش (Cranking).", "افحص الخلوص الهوائي ونظافة رأس الحساس من رايش الحديد."],
            ["الأوسيلوسكوب هو الأداة الحاسمة لرؤية انتظام أسنان الحدافة واكتشاف سن مكسور أو انعكاس قطبية."],
            ["مرر قطعة حديد قرب رأس الحساس أثناء القياس على mV AC للتأكد من توليد نبضة."],
            ["تحقق من سلامة العزل (Shield) وعدم تلامس السلك مع مواسير العادم."],
            ["لا تحقن أي جهد في طرفي الحساس الحثي."],
            [], ["SRC_BOSCH_EDC7C32", "SRC_MAN_WORKSHOP_REF"], "REFERENCE_ONLY"
        ),
        _sensor(
            "sens_cam_phase", "حساس دوران الكامات (الطور / التزامن)", "Camshaft Position Sensor", "Nockenwellensensor",
            "التوقيت والدوران", ["51.27120.7037", "51.27120.0016"], "MAN / Bosch", ["51.27120.7037"],
            "INDUCTIVE", "تحديد شوط الضغط والأسطوانة رقم 1 لمزامنة ترتيب الحقن (1-5-3-6-2-4) مع حساس الكرنك.",
            d20_26, tg_all, "بجوار ترس عمود الكامات في مقدمة أو مؤخرة رأس المحرك حسب الجيل",
            2, "قد يكون حثياً (2 طرف) أو تأثير هول (3 أطراف) حسب الجيل — لا تفترض النوع من عدد الأطراف فقط",
            [
                {"pinNumber": "1", "functionAr": "إشارة الكامات 1", "functionEn": "Camshaft Signal 1", "supplyVoltage": None, "groundType": None, "signalType": "Inductive / Hall", "ecuCorrespondingPin": "راجع مخطط VIN", "wireColor": None, "verificationStatus": "REFERENCE_ONLY"},
                {"pinNumber": "2", "functionAr": "إشارة الكامات 2", "functionEn": "Camshaft Signal 2", "supplyVoltage": None, "groundType": None, "signalType": "Return", "ecuCorrespondingPin": "راجع مخطط VIN", "wireColor": None, "verificationStatus": "REFERENCE_ONLY"}
            ],
            "حسب النوع (ذاتي للحثي / 5V لهول)", "مرجعي من EDC", "نبضات تزامن الكامات",
            "موجة متزامنة بنسبة 1:2 مع حساس الكرنك", "يجب فحص التزامن بالأوسيلوسكوب ثنائي القناة مع حساس الكرنك",
            True, "مسموح للنوع الحثي فقط بعد التحقق من رقم القطعة وفصل الفيشة",
            "0 V عند التوقف", "نبضات متزامنة مع دوران المحرك", None,
            "ecu_edc7c32", "راجع مخطط VIN", None,
            ["تأخر التشغيل أو عدم التشغيل", "عدم تزامن التوقيت بعد فك ترس التوقيت أو الطرمبة"],
            ["00190", "03004"],
            ["تحقق من رقم القطعة لتحديد ما إذا كان الحساس حثياً أم Hall Effect قبل أي قياس مقاومة."],
            ["قارن قناة الكامات وقناة الكرنك معاً للتحقق من عدم وجود إزاحة ميكانيكية في التوقيت."],
            ["فحص استجابة النبضة خارجياً حسب نوع الحساس."],
            ["تأكد من عدم عكس قطبية السلكين في الحساس الحثي لأن ذلك يفسد التزامن."],
            ["يُمنع فحص المقاومة إذا كان الحساس من نوع Hall Effect (إلكتروني)."],
            [], ["SRC_BOSCH_EDC7C32"], "VERIFIED_SUPPLIER"
        ),
        _sensor(
            "sens_low_fuel_press", "حساس ضغط الوقود المنخفض (التغذية)", "Low-Pressure Fuel Supply Sensor", "Kraftstoffniederdrucksensor",
            "نظام الوقود والحقن", ["51.27421-xxxx"], "Bosch / MAN", ["Bosch Low-Pressure Fuel Sensor"],
            "ANALOG", "مراقبة ضغط الوقود القادم من مضخة التغذية بعد الفلتر إلى مضخة الضغط العالي CP3.",
            d20_26 + ["eng_d0836"], tg_all, "على جسم فلتر الوقود الرئيسي (Fuel Service Center)",
            3, "فيشة 3 أطراف (5V / GND / Signal)", [],
            "5.0 V ± 0.1 V DC", "أرضي EDC", "تماثلي (0.5–4.5V)", "جهد متناسب مع ضغط خط التغذية المنخفض",
            "ضغط التغذية الطبيعي عادة 4.5 – 7.5 بار عند التشغيل (تحقق من مواصفات المحرك)", False, "غير مسموح",
            "~0.5 V عند زوال الضغط", "ضغط تغذية مستقر ~5–6 بار", "هبوط الضغط تحت الحمل يشير لانسداد الفلتر أو ضعف المضخة",
            "ecu_edc7c32", "راجع مخطط VIN", None,
            ["كود SPN 00094 متبوعاً بانخفاض ضغط المسطرة SPN 03776", "تقطيع المحرك وضعف العزم عند الصعود"],
            ["00094", "03776"],
            ["قس تغذية 5V والأرضي، وقارن قراءة جهاز الفحص بساعة ضغط ميكانيكية على مدخل الفلتر."],
            ["راقب عدم هبوط الجهد لحظياً عند التسارع."],
            ["فحص خطي بمضخة هواء معايرة ومصدر 5V."],
            ["تحقق من نظافة الفيشة من الديزل."],
            ["لا تقس المقاومة على أطراف الحساس."],
            [], ["SRC_MAN_WORKSHOP_REF"], "REFERENCE_ONLY"
        ),
        _sensor(
            "sens_oil_level", "حساس مستوى زيت المحرك", "Engine Oil Level Sensor", "Ölstandssensor",
            "نظام التزييت", ["51.27421-xxxx"], "MAN / Hella", [], "PWM",
            "قياس مستوى وجودة/حرارة زيت المحرك في الكارتير وإرساله للكمبيوتر المركزي/EDC.",
            d20_26, tg_all, "أسفل أو جانب كارتير الزيت", 3, "تحقق من مخطط VIN لترقيم الأطراف", [],
            None, None, "رقمية / PWM / حرارية حسب الجيل", None, None, False, None, None, None, None,
            "ecu_zbr2", None, None, ["قراءة مستوى زيت غير منطقية على الشاشة رغم سلامة المقاس اليدوي"], ["00098"],
            ["افحص مستوى الزيت بالمقاس اليدوي أولاً على أرض مستوية.", "تحقق من سلامة الضفيرة أسفل الكارتير من الصدمات والزيت."],
            ["فحص نبضة PWM عند توفر مواصفات الجيل."], [], ["تحقق من الاستمرارية للوحدة."], ["لا تستبدل الحساس قبل التحقق من ضفيرة الكارتير."],
            [], ["SRC_MAN_WORKSHOP_REF"], "REFERENCE_ONLY"
        ),
        _sensor(
            "sens_oil_temp", "حساس حرارة زيت المحرك", "Engine Oil Temperature Sensor", "Öltemperatursensor",
            "نظام التزييت", [], "MAN / Bosch", [], "NTC",
            "مراقبة حرارة زيت المحرك لحماية التزييت والتحكم بسرعة المروحة.",
            d20_26, tg_all, "قرب مبرد الزيت أو مدمج مع حساس الضغط في بعض الإصدارات", 2, "فيشة 2 طرف NTC (أو مدمج 4 أطراف)", [],
            "5.0 V Pull-up", "أرضي EDC", "NTC", "جهد يتناقص بارتفاع حرارة الزيت", None, True, "مسموح بعد فصل الفيشة للنسخة المستقلة",
            None, "حرارة تشغيل طبيعية ~85–110°C", None, "ecu_edc7c32", None, None,
            ["قراءة حرارة زيت شاذة أو إنذار مبكر"], ["00175"],
            ["تحقق من جهد Pull-up 5V ومقاومة NTC بعد فصل الفيشة."], [], [], ["فحص الفيشة من تسرب الزيت."], ["لا تفك الحساس والزيت ساخن."],
            [], ["SRC_MAN_WORKSHOP_REF"], "REFERENCE_ONLY"
        ),
        _sensor(
            "sens_coolant_level", "حساس مستوى مياه التبريد", "Coolant Level Sensor", "Kühlmittelstandssensor",
            "التبريد والحرارة", ["81.27421-xxxx"], "MAN / Hella", [], "HALL_EFFECT",
            "رصد انخفاض مستوى سائل التبريد في قربة التمدد وإرسال تحذير فوري إلى ZBR2 ولوحة العدادات.",
            d20_26, tg_all, "مدمج في أسفل قربة مياه التبريد (Expansion Tank)", 2, "تحقق من النوع (عوامة مغناطيسية Reed / Hall)", [],
            None, None, "رقمي ON/OFF أو مقاومتي", None, None, True, "فحص الاستمرارية لعوامة Reed بعد فصل الفيشة",
            None, None, None, "ecu_zbr2", None, None,
            ["إضاءة تحذير نقص المياه رغم امتلاء القربة (تعليق العوامة المغناطيسية داخل القربة)"], ["00111"],
            ["تحقق أولاً من امتلاء القربة وعدم غرق العوامة المغناطيسية.", "افحص الفيشة من الأملاح والتآكل."], [], [], [], ["لا تفتح غطاء القربة والمحرك ساخن!"],
            [], ["SRC_MAN_WORKSHOP_REF"], "REFERENCE_ONLY"
        ),
        _sensor(
            "sens_baro_press", "حساس الضغط الجوي المحيط (Barometric)", "Ambient / Barometric Pressure Sensor", "Atmosphärendrucksensor",
            "التيربو والهواء", [], "Bosch (مدمج غالباً داخل EDC)", [], "ANALOG",
            "قياس الضغط الجوي المحيط لتعويض الارتفاع عن سطح البحر ومعايرة حساس ضغط التيربو.",
            d20_26, tg_all, "مدمج داخلياً داخل وحدة EDC7C32 / EDC17CV42", None, "مدمج داخل العقل — يُقرأ عبر جهاز الفحص فقط", [],
            "داخلي 5V", "داخلي", "قراءة رقمية عبر جهاز التشخيص", None, "~950 – 1020 mbar عند مستوى سطح البحر", False, "غير متاح خارجياً",
            "يُقارن مع حساس ضغط التيربو عند إطفاء المحرك", None, None, "ecu_edc7c32", "داخلي", None,
            ["اختلال مقارنة ضغط التيربو والضغط الجوي", "دخان في المرتفعات"], ["00108"],
            ["قارن قيمة Barometric Pressure على جهاز الفحص مع الارتفاع الجغرافي الفعلي لموقع الورشة."], [], [], [], ["لا تفتح غطاء وحدة EDC!"],
            [], ["SRC_BOSCH_EDC7C32"], "VERIFIED_SUPPLIER"
        ),
        _sensor(
            "sens_fuel_temp", "حساس حرارة الوقود", "Fuel Temperature Sensor", "Kraftstofftemperatursensor",
            "نظام الوقود والحقن", ["51.27421-xxxx"], "Bosch", [], "NTC",
            "قياس حرارة الديزل لتعويض تغير كثافة الوقود في حساب كمية الحقن وحماية مضخة الضغط العالي.",
            d20_26, tg_all, "على خط تغذية الوقود أو جسم الفلتر", 2, "فيشة 2 طرف NTC", [],
            "5.0 V Pull-up", "أرضي EDC", "NTC", "جهد ينخفض مع ارتفاع حرارة الوقود", None, True, "مسموح بعد فصل الفيشة",
            "يطابق حرارة الجو عند المحرك البارد", None, None, "ecu_edc7c32", None, None,
            ["تأثير طفيف على استهلاك الوقود أو إنذار ارتفاع حرارة الديزل"], ["00174"],
            ["قارن قراءة حرارة الوقود على جهاز الفحص مع حرارة المياه والجو صباحاً قبل التشغيل."], [], [], [], ["لا تقس المقاومة والفيشة متصلة."],
            [], ["SRC_MAN_WORKSHOP_REF"], "REFERENCE_ONLY"
        ),
        _sensor(
            "sens_vgt_pos", "حساس وضعية مشغل التيربو الإلكتروني (VGT)", "VGT Turbo Actuator Position Sensor", "Turbolader-Stellglied Positionssensor",
            "التيربو والهواء", [], "BorgWarner / Garrett / Holset", [], "CAN",
            "إبلاغ وحدة EDC17 بالوضعية الفعلية لريش التيربو المتغير ومقارنتها بالوضعية المطلوبة.",
            ["eng_d2676_e6", "eng_d1556"], ["truck_tgx", "truck_tgs", "truck_ntg"], "مدمج داخل مشغل التيربو الإلكتروني VGT على جسم التيربو",
            4, "فيشة 4 أطراف (24V / GND / CAN-H / CAN-L) — تحقق من مخطط VIN", [],
            "24 V DC للتشغيل", "أرضي شاصي", "اتصال CAN رقمي (أو PWM في بعض النسخ)", "حزم CAN ثنائية الاتجاه",
            "تتبع فوري بين المطلوب والفعلي دون تيبس ميكانيكي", False, "غير مسموح — وحدة ذكية",
            "يقوم المشغل بدورة معايرة سريعة عند فتح الكونتاك", None, None, "ecu_edc17cv42", None, None,
            ["عدم تطابق ضغط التيربو المطلوب مع الفعلي", "ضعف عزم حاد وإضاءة لمبة المحرك"], ["00102", "03088"],
            ["افحص التغذية 24V والأرضي وخطوط CAN على فيشة المشغل.", "افصل ذراع التيربو ميكانيكياً وتحقق من سلاسة حركة ريش التيربو باليد قبل استبدال المشغل."],
            ["فحص حزم CAN على فيشة المشغل."], [], [], ["لا تفصل المشغل دون إعادة المعايرة الموصى بها بعد التركيب."],
            [], ["SRC_BOSCH_EDC17CV42"], "REFERENCE_ONLY"
        ),
        _sensor(
            "sens_accel_pedal", "حساس دعسة الوقود (دواسة التسارع)", "Accelerator Pedal Position Sensor", "Fahrpedalgeber",
            "القيادة والقير", ["81.25937-xxxx"], "MAN / Hella / VDO", [], "PWM",
            "تحويل زاوية ضغط السائق على دواسة الوقود إلى إشارة مزدوجة للأمان تُرسل إلى FFR / PTM.",
            d20_26, tg_all, "مدمج في مجموعة دواسة الوقود داخل الكابينة", 6, "فيشة متعددة الأطراف تحتوي على قناتين مستقلتين ومفتاح Idle/Kickdown", [],
            "تغذية منظمة من FFR / PTM", "أرضي مزدوج", "PWM مزدوج أو تماثلي مزدوج متعاكس", "قناتان متكاملتان للتأكد من المعقولية",
            "استجابة سلسة من 0% (سلو) إلى 100% (دعسة كاملة)", False, "غير مسموح لنسخ Hall/PWM",
            "0% عند تحرير الدواسة", "تدرج منتظم دون قفزات", None, "ecu_ffr", None, None,
            ["استقرار دوران المحرك على سلو مرتفع (~1000-1200 RPM) وعدم استجابة الدعسة"], ["00091"],
            ["راقب القناتين 1 و2 معاً في Live Data أثناء الضغط البطيء على الدواسة للتأكد من عدم انقطاع أي قناة."],
            ["فحص موجة PWM على كلا المسارين."], [], ["تحقق من خلو الفيشة من الرطوبة والغبار أسفل أرضية الكابينة."], [],
            [], ["SRC_MAN_WORKSHOP_REF"], "REFERENCE_ONLY"
        ),
        _sensor(
            "sens_gearbox_input", "حساس سرعة دخل القير (Input Shaft)", "Gearbox Input Shaft Speed Sensor", "Getriebeeingangsdrehzahlsensor",
            "القيادة والقير", [], "ZF", [], "HALL_EFFECT",
            "قياس سرعة عمود دخل القير لمزامنة التعشيق واكتشاف انزلاق الدبرياج عبر TCU.",
            d20_26, tg_all, "مدمج داخل وحدة الميكاترونيك أعلى قير ZF AS-Tronic / TraXon", None, "داخلي ضمن وحدة التحكم بالقير", [],
            "داخلي من TCU", "داخلي", "Hall Effect رقمي", "موجة مربعة متناسبة مع سرعة الدخل",
            "تطابق سرعة المحرك RPM عند تعشيق الدبرياج بالكامل", False, "غير مسموح",
            "0 RPM", "تطابق RPM المحرك في وضع الحياد N مع تحرير الدبرياج", None, "ecu_tcu", "داخلي", None,
            ["رفض القير التعشيق أو ظهور خطأ دبرياج وانزلاق"], ["03190"],
            ["قارن Input Speed مع Engine RPM في Live Data أثناء التشغيل."], [], [], [], [],
            [], ["SRC_MAN_WORKSHOP_REF"], "REFERENCE_ONLY"
        ),
        _sensor(
            "sens_gearbox_output", "حساس سرعة خرج القير (التاكوجراف / Output)", "Gearbox Output Speed Sensor (KITAS)", "Getriebeausgangsdrehzahlsensor",
            "القيادة والقير", [], "VDO / Continental / ZF", [], "ACTIVE_SPEED",
            "قياس سرعة خرج القير وتغذية التاكوجراف الرقمي وTCU وFFR بالسرعة الفعلية للمركبة.",
            d20_26, tg_all, "على مخرج القير الخلفي بجوار فلنجة عمود الكردان", 4, "فيشة KITAS رباعية محكمة ومختومة (مشفرة للتاكوجراف)", [],
            "تغذية من التاكوجراف (~8V في KITAS)", "أرضي تاكوجراف", "إشارة رقمية مشفرة + نبضة سرعة", "موجة مربعة + بيانات مشفرة",
            "تتناسب خطياً مع سرعة الشاحنة", False, "غير مسموح",
            "0 كم/س عند التوقف", None, None, "ecu_tcu", None, None,
            ["توقف عداد السرعة", "تقييد سرعة الشاحنة ورفض التبديل للغيارات العليا"], ["00084"],
            ["افحص سلامة السلك المصفح والفيشة قرب عمود الكردان.", "تذكر أن استبدال حساس KITAS يتطلب إقران/معايرة التاكوجراف."], [], [], [], ["حساس KITAS خاضع لأختام ولوائح التاكوجراف القانونية."],
            [], ["SRC_MAN_WORKSHOP_REF"], "REFERENCE_ONLY"
        ),
        _sensor(
            "sens_gear_pos", "حساسات وضعيات التعشيق (Gear/Range/Splitter)", "Gear & Range Position Sensors", "Gangerkennungssensoren",
            "القيادة والقير", [], "ZF", [], "INDUCTIVE",
            "تحديد وضعية الغيار المختار والمدى (Range) والمقسم (Splitter) لوحدة TCU أو FFR.",
            d20_26, tg_all, "مدمجة داخل مشغل القير ZF أو على جسم القير اليدوي", None, "راجع طراز القير (AS-Tronic مقابل 16S يدوي)", [],
            None, None, "حثية / هول", None, None, False, None, None, None, None, "ecu_tcu", None, None,
            ["القير لا يعشق غياراً محدداً أو يعيد الغيار السابق"], ["03190"],
            ["تحقق من ضغط الهواء المغذي لدائرة القير (> 8 بار) قبل اتهام الحساسات."], [], [], [], [],
            [], ["SRC_MAN_WORKSHOP_REF"], "REFERENCE_ONLY"
        ),
        _sensor(
            "sens_clutch_pos", "حساس وضعية شوط الدبرياج", "Clutch Travel / Position Sensor", "Kupplungswegsensor",
            "القيادة والقير", [], "ZF / WABCO", [], "HALL_EFFECT",
            "قياس شوط ذراع الدبرياج بدقة لحساب نقطة التلامس (Kiss Point) ونسبة تآكل الدبرياج.",
            d20_26, tg_all, "مدمج في مشغل الدبرياج (Clutch Actuator / ConAct) على جرس القير", 4, "تحقق من مخطط VIN لطراز القير", [],
            "5V من TCU / FFR", "أرضي إلكتروني", "إشارة خطية / PWM", None, "تغير سلس في القراءة المليمترية عند تشغيل وفصل الدبرياج", False, "غير مسموح",
            None, None, None, "ecu_tcu", None, None,
            ["فشل إجراء تعليم الدبرياج (Clutch Teach-in)", "نتعة قوية عند الانطلاق أو عدم تعشيق الغيار"], ["03192"],
            ["تحقق من خلو مشغل الدبرياج من تسريب الهواء أو تآكل الميكانيكا (البليه/الشوكة) ثم راقب قراءة الشوط في Live Data."], [], [], [], [],
            [], ["SRC_MAN_WORKSHOP_REF"], "REFERENCE_ONLY"
        ),
        _sensor(
            "sens_abs_wheel", "حساس سرعة العجلات ABS (لكل محور)", "ABS Wheel Speed Sensor", "ABS-Raddrehzahlsensor",
            "الفرامل والتعليق", ["81.27120-xxxx"], "WABCO / Knorr-Bremse", [], "INDUCTIVE",
            "قياس سرعة دوران كل عجلة لمنع الانغلاق ABS والانزلاق ASR وإرسال الإشارة إلى EBS5.",
            [], tg_all, "مثبت داخل صرة العجلة مقابل الترس المسنن (Pole Wheel) على كل محور", 2, "فيشة 2 طرف قياسية WABCO", [],
            "ذاتي التوليد AC", "تفاضلي", "إشارة جيبية AC", "موجة جيبية منتظمة عند تدوير العجلة",
            "مقاومة الملف النموذجية ≈ 1100–1800 Ω (بعد فصل الفيشة)", True, "مسموح قياس مقاومة الملف بعد فصل الفيشة",
            "0 V AC والعجلة ثابتة", "> 0.2 V AC عند تدوير العجلة باليد بسرعة 1 دورة/ثانية", None, "ecu_ebs5", None, None,
            ["إضاءة لمبة ABS/EBS وتعطل مانع الانغلاق", "تدخل خاطئ لـ ABS عند السرعات المنخفضة بسبب اتساع الخلوص"], ["00789", "00790"],
            ["ادفع الحساس حتى يلامس الترس المسنن ثم دع العجلة تضبط الخلوص ذاتياً (لا تطرق بعنف).", "قس مقاومة الملف بين الطرفين وتأكد من عدم وجود قصر مع جسم المحور."],
            ["فحص تساوي قمم الموجة الجيبية لاكتشاف ترس مسنن معوّج أو متآكل."], [], ["افحص سلك الحساس من القطع عند حركة الدركسيون في المحور الأمامي."],
            ["نظام سلامة حرج: اختبر الفرامل بأمان بعد أي عمل في المحاور."],
            [], ["SRC_WABCO_EBS_ECAS"], "VERIFIED_SUPPLIER"
        ),
        _sensor(
            "sens_air_pressure", "حساس ضغط الهواء (الدوائر 1 و2)", "Air Brake Circuit Pressure Sensor", "Vorratsdrucksensor Bremskreis",
            "الفرامل والتعليق", ["81.27421-xxxx"], "WABCO / Knorr / MAN", [], "ANALOG",
            "قياس ضغط الهواء في خزانات الفرامل (دائرة 1 و2) وعرضه على لوحة العدادات عبر ZBR2/ECAM.",
            [], tg_all, "على وحدة توزيع الهواء ECAM / صمام الحماية الرباعي", 3, "فيشة 3 أطراف", [],
            "5V أو 24V حسب النسخة — تحقق من رقم القطعة", "أرضي", "تماثلي", None, "ضغط تشغيل 8.5 – 10.5 بار (أو حتى 12.5 بار في الأنظمة الحديثة)", False, "غير مسموح",
            None, None, None, "ecu_zbr2", None, None,
            ["إنذار انخفاض ضغط الهواء رغم امتلاء الخزانات فعلياً"], ["00046"],
            ["قارن قراءة لوحة العدادات بمانومتر هواء ميكانيكي متصل بفتحة الاختبار Test Port."], [], [], [], ["لا تفك الحساس قبل تفريغ ضغط الخزان بالكامل!"],
            [], ["SRC_WABCO_EBS_ECAS"], "REFERENCE_ONLY"
        ),
        _sensor(
            "sens_brake_wear", "حساس تآكل أقمشة الفرامل", "Brake Pad Wear Sensor", "Bremsbelagverschleißsensor",
            "الفرامل والتعليق", [], "Knorr / WABCO", [], "RESISTIVE",
            "قياس نسبة تآكل تيل الفرامل على كل عجلة وإبلاغ EBS5/ZBR2.",
            [], tg_all, "مثبت داخل الكاليبر (Brake Caliper) عند كل عجلة قرصية", 3, "تحقق من النوع (مقاومي مستمر أم سلك قطع)", [],
            "5V من معدّل المحور", "أرضي", "مقاومي خطي (Potentiometer)", None, "0% إلى 100% نسبة تآكل في جهاز الفحص", True, "مسموح بعد فصل الفيشة",
            None, None, None, "ecu_ebs5", None, None,
            ["ظهور تحذير تآكل الفرامل مبكراً أو انقطاع إشارة أحد العجلات"], ["03200"],
            ["افحص سمك التيل بصرياً أولاً، ثم افحص الضفيرة الحرارية قرب الكاليبر."], [], [], [], [],
            [], ["SRC_WABCO_EBS_ECAS"], "REFERENCE_ONLY"
        ),
        _sensor(
            "sens_ecas_height", "حساس ارتفاع التعليق الهوائي (ECAS)", "ECAS Axle Height / Level Sensor", "ECAS-Wegsensor",
            "الفرامل والتعليق", ["81.25937-xxxx"], "WABCO", [], "INDUCTIVE",
            "قياس ارتفاع الشاصي بالنسبة للمحاور لإرسال أوامر النفخ أو التفريغ إلى صمامات ECAS.",
            [], tg_all, "مثبت على الشاصي ومتصل بذراع ميكانيكي بالمحور الخلفي/الأمامي", 2, "فيشة 2 طرف WABCO حثي (أو 3 أطراف Hall في النسخ الأحدث)", [],
            "إشارة استثارة من ECAS", "مرجعي", "حثي متغير المحاثة", None, "مقاومة الملف الحثي النموذجية ≈ 100–140 Ω (تحقق من نوع الحساس)", True, "مسموح للنوع الحثي ذي الطرفين بعد فصل الفيشة",
            None, None, None, "ecu_ecas", None, None,
            ["ميلان الشاحنة أو عدم استجابة الرفع والخفض", "كود ECAS SPN 03100"], ["03100"],
            ["افحص سلامة الذراع البلاستيكي/المعدني الميكانيكي أولاً.", "افحص مقاومة الملف واستمرارية الضفيرة إلى وحدة ECAS."], [], [], [],
            ["تحذير: ثبت الشاصي بدعامات قبل العمل قرب الوسائد الهوائية."],
            [], ["SRC_WABCO_EBS_ECAS"], "VERIFIED_SUPPLIER"
        ),
        _sensor(
            "sens_airbag_press", "حساس ضغط الوسائد الهوائية (حمل المحور)", "Air Suspension Bellows Pressure Sensor", "Luftbalgdrucksensor",
            "الفرامل والتعليق", [], "WABCO", [], "ANALOG",
            "قياس ضغط الهواء داخل الوسائد الهوائية لحساب وزن حمل المحور وتوزيع الفرامل.",
            [], tg_all, "على خط هواء الوسائد الهوائية الخلفية", 3, "فيشة 3 أطراف", [],
            "5V من ECAS/EBS", "أرضي", "تماثلي", None, None, False, "غير مسموح", None, None, None, "ecu_ecas", None, None,
            ["قراءة حمل محور غير صحيحة"], ["03100"], ["تحقق من عدم وجود تسريب هواء وتطابق القراءة مع مانومتر خارجي."], [], [], [], [],
            [], ["SRC_WABCO_EBS_ECAS"], "REFERENCE_ONLY"
        ),
        _sensor(
            "sens_nox", "حساس أكاسيد النيتروجين NOx (أمامي/خلفي)", "NOx Sensor (Upstream / Downstream)", "NOx-Sensor",
            "معالجة العادم SCR/DPF", ["51.15408-xxxx"], "Continental / Bosch", [], "CAN",
            "قياس تركيز أكاسيد النيتروجين في غازات العادم قبل وبعد دبة SCR لضبط حقن AdBlue.",
            ["eng_d2066_e5", "eng_d2676_e5", "eng_d2676_e6", "eng_d1556", "eng_d3876"], ["truck_tgx", "truck_tgs", "truck_ntg"],
            "مثبت على ماسورة العادم قبل وبعد دبة المحفز مع وحدة تحكم صغيرة مدمجة بالسلك", 4, "فيشة 4 أطراف (24V / GND / CAN-H / CAN-L)", [],
            "24.0 – 28.4 V DC (للسخان والمعالج)", "أرضي Terminal 31", "رقمية عبر Exhaust CAN", "رسائل J1939 بعد بلوغ حرارة الندى",
            "لا يبدأ القراءة إلا بعد تسخين العادم (> ~180°C) لتجنب صدمة الرطوبة", False, "غير مسموح — وحدة ذكية",
            "في وضع الاستعداد", "قراءة PPM متغيرة حسب الحمل وحقن AdBlue", None, "ecu_scr", "Exhaust CAN (B25 في EDC7)", None,
            ["إنذار فشل نظام الانبعاثات وتقييد عزم المحرك أو السرعة (20 كم/س)", "كود SPN 04094 / 05246"], ["04094", "05246"],
            ["تحقق من وصول 24V والأرضي وسلامة Exhaust CAN (60 Ω والبطارية مفصولة) قبل استبدال الحساس باهظ الثمن."], [], [], [],
            ["لا تسقط الحساس السيراميكي على الأرض ولا تفكه ساخناً."],
            [], ["SRC_BOSCH_EDC17CV42"], "VERIFIED_SUPPLIER"
        ),
        _sensor(
            "sens_egt", "حساسات حرارة غازات العادم (EGT قبل/بعد DOC/DPF/SCR)", "Exhaust Gas Temperature Sensor", "Abgastemperatursensor",
            "معالجة العادم SCR/DPF", ["51.27421-xxxx"], "Bosch / Sensata", [], "PTC",
            "مراقبة حرارة العادم لحماية التيربو وإدارة تجديد فلتر البيئة DPF وبدء حقن AdBlue.",
            ["eng_d2066_e5", "eng_d2676_e6", "eng_d1556", "eng_d3876"], ["truck_tgx", "truck_tgs", "truck_ntg"],
            "على طول دبة العادم (قبل DOC، قبل DPF، بعد DPF، قبل SCR)", 2, "فيشة 2 طرف (غالباً PTC بلاتيني PT200 — تحقق من نوع القطعة)", [],
            "5V Pull-up", "أرضي EDC", "PTC (تزداد المقاومة بارتفاع الحرارة)", None, "حوالي ~200 Ω عند 0°C لنوع PT200 (تحقق من رقم القطعة)", True, "مسموح بعد فصل الفيشة",
            "يجب أن تتقارب قراءات جميع حساسات العادم مع حرارة الجو صباحاً قبل التشغيل!", None, None, "ecu_edc17cv42", None, None,
            ["فشل تجديد DPF أو توقف حقن AdBlue"], ["04094"],
            ["الاختبار الأسرع: قارن قراءات جميع حساسات حرارة العادم والمحرك بارد تماماً — الحساس الشاذ يظهر فوراً."], [], [], [],
            ["تحذير حرارة فائقة: اترك دبة العادم تبرد تماماً قبل اللمس."],
            [], ["SRC_BOSCH_EDC17CV42"], "REFERENCE_ONLY"
        ),
        _sensor(
            "sens_dpf_diff", "حساس الضغط التفاضلي لفلتر البيئة DPF", "DPF Differential Pressure Sensor", "Differenzdrucksensor DPF",
            "معالجة العادم SCR/DPF", ["51.27421-xxxx"], "Bosch / Sensata", [], "ANALOG",
            "قياس فرق الضغط بين مدخل ومخرج فلتر الجسيمات DPF لتحديد نسبة امتلائه بالسخام وطلب التجديد.",
            ["eng_d2676_e6", "eng_d1556", "eng_d3876"], ["truck_tgx", "truck_tgs", "truck_ntg"],
            "قرب دبة العادم متصل بأنبوبين معدنيين/مطاطيين قبل وبعد DPF", 3, "فيشة 3 أطراف (5V / GND / Signal)", [],
            "5.0 V ± 0.1 V DC", "أرضي EDC", "تماثلي (0.5–4.5V)", None, "0 mbar (~0.5V) والمحرك متوقف", False, "غير مسموح",
            "0 mbar (أي قراءة شاذة تعني عطل الحساس أو انسداد الأنابيب)", "قراءة منخفضة (< 15–25 mbar لفلتر نظيف)", None, "ecu_edc17cv42", None, None,
            ["طلب تجديد متكرر أو امتلاء DPF وتقييد العزم"], ["04094"],
            ["انفخ أنابيب الضغط بهواء معتدل وتحقق من عدم تشقق الخراطيم أو انسدادها بالسخام قبل تبديل الحساس."], [], [], [], [],
            [], ["SRC_BOSCH_EDC17CV42"], "REFERENCE_ONLY"
        ),
        _sensor(
            "sens_adblue_level", "حساس مستوى AdBlue (اليوريا)", "AdBlue / DEF Level Sensor", "AdBlue-Füllstandssensor",
            "معالجة العادم SCR/DPF", [], "MAN / Bosch", [], "ANALOG",
            "قياس مستوى سائل AdBlue داخل الخزان لمنع التشغيل الجاف للمضخة وتنبيه السائق.",
            ["eng_d2066_e5", "eng_d2676_e5", "eng_d2676_e6", "eng_d1556"], ["truck_tgx", "truck_tgs", "truck_ntg"],
            "داخل وحدة سحب خزان AdBlue", 4, "مدمج مع حساس حرارة/جودة اليوريا في وحدة الخزان", [],
            "من وحدة SCR/DCU", "أرضي", "مقاومي / CAN حسب الجيل", None, "0% – 100%", False, None, None, None, None, "ecu_scr", None, None,
            ["إنذار فراغ خزان AdBlue رغم امتلائه وتفعيل حد السرعة"], ["04094", "05246"],
            ["افحص جودة السائل وتأكد من عدم تبلور اليوريا حول العوامة أو المسبار."], [], [], [], [],
            [], ["SRC_BOSCH_EDC17CV42"], "REFERENCE_ONLY"
        ),
        _sensor(
            "sens_adblue_quality", "حساس جودة وتركيز AdBlue (32.5%)", "AdBlue Quality / Concentration Sensor", "AdBlue-Qualitätssensor",
            "معالجة العادم SCR/DPF", [], "Continental / Bosch", [], "CAN",
            "قياس تركيز اليوريا بالموجات فوق الصوتية للتأكد من مطابقتها للمعيار ISO 22241 (32.5%).",
            ["eng_d2676_e6", "eng_d1556", "eng_d3876"], ["truck_tgx", "truck_tgs", "truck_ntg"],
            "مدمج في قاع وحدة سحب خزان AdBlue (يورو 6)", 4, "اتصال CAN أو SENT مع DCU", [],
            "12/24V حسب النسخة", "أرضي", "CAN / SENT رقمي", None, "تركيز قياسي 32.5% ± 1.5%", False, "غير مسموح",
            None, "32.5%", None, "ecu_scr", None, None,
            ["إنذار سوء جودة اليوريا وتقييد العزم التنظيمي"], ["05246"],
            ["اختبر سائل الخزان بجهاز Refractometer (يجب أن يكون 32.5%) وتأكد من عدم وجود تلوث بالديزل أو الماء."], [], [], [], [],
            [], ["SRC_BOSCH_EDC17CV42"], "REFERENCE_ONLY"
        ),
        _sensor(
            "sens_adblue_temp", "حساس حرارة AdBlue", "AdBlue Temperature Sensor", "AdBlue-Temperatursensor",
            "معالجة العادم SCR/DPF", [], "Bosch / MAN", [], "NTC",
            "مراقبة حرارة سائل اليوريا لتفعيل دائرة التسخين ومنع تجمده تحت -11°C.",
            ["eng_d2066_e5", "eng_d2676_e6"], ["truck_tgx", "truck_tgs", "truck_ntg"],
            "مدمج مع مسبار خزان AdBlue", 2, "مدمج داخل فيشة وحدة الخزان", [],
            "5V Pull-up", "أرضي DCU", "NTC", None, None, True, "فحص مقاومة NTC بعد فصل الفيشة",
            None, None, None, "ecu_scr", None, None,
            ["عدم تشغيل سخان الخزان في الشتاء أو توقف نظام SCR"], ["04094"],
            ["قارن قراءة حرارة اليوريا بحرارة الجو المحيط على جهاز الفحص."], [], [], [], [],
            [], ["SRC_BOSCH_EDC17CV42"], "REFERENCE_ONLY"
        ),
        _sensor(
            "sens_ambient_temp", "حساس درجة الحرارة الخارجية", "Ambient Air Temperature Sensor", "Außentemperatursensor",
            "التبريد والحرارة", ["81.27421-xxxx"], "MAN", [], "NTC",
            "قياس حرارة الجو الخارجي لعرضها على الشاشة وتزويد ZBR2 والتكييف وSCR بالمرجع الحراري.",
            [], tg_all, "خلف الصدام الأمامي أسفل الشبكة الأمامية", 2, "فيشة 2 طرف NTC", [],
            "5V Pull-up من ZBR2", "أرضي ZBR2", "NTC", None, None, True, "مسموح بعد فصل الفيشة",
            "تطابق حرارة الجو الفعلي", None, None, "ecu_zbr2", None, None,
            ["عرض حرارة شاذة (-40°C أو +85°C) مما يعطل عمل التكييف أو يؤثر على SCR"], ["00171"],
            ["تحقق من سلامة السلك والفيشة خلف الصدام الأمامي (معرضة للماء والأملاح)."], [], [], [], [],
            [], ["SRC_MAN_WORKSHOP_REF"], "REFERENCE_ONLY"
        )
    ]
    from kb_sensors_extra import enrich_and_append_sensors
    return enrich_and_append_sensors(base_sensors, _sensor)


def build_measurement_specs():
    return [
        {"id": "ms_term30_24v", "titleAr": "تغذية النظام 24V (Terminal 30 / 15)", "titleEn": "24V System Supply", "parameter": "Voltage", "conditionAr": "الكونتاك ON (محرك متوقف 24.0–25.6V / محرك يعمل 27.2–28.4V)", "minExpected": 23.5, "maxExpected": 28.8, "unit": "V", "referencePointAr": "Terminal 31 (أرضي الشاصي / سالب البطارية)", "safetyWarningAr": "لا تحقن 24V في أطراف إشارة 5V.", "applicableEngineIds": [], "applicableModuleIds": ["ecu_edc7c32", "ecu_ffr", "ecu_zbr2"], "sourceRefs": ["SRC_BOSCH_EDC7C32"], "verificationStatus": "VERIFIED_OEM"},
        {"id": "ms_gnd_drop", "titleAr": "هبوط الجهد المسموح على الأرضي Terminal 31", "titleEn": "Ground Terminal 31 Voltage Drop", "parameter": "Voltage", "conditionAr": "الدائرة تحت الحمل والكونتاك ON", "minExpected": 0.0, "maxExpected": 0.2, "unit": "V", "referencePointAr": "القطب السالب للبطارية مباشرة", "safetyWarningAr": "لا تقس المقاومة Ω في دائرة موصلة بالطاقة.", "applicableEngineIds": [], "applicableModuleIds": ["ecu_edc7c32", "ecu_ffr", "ecu_zbr2"], "sourceRefs": ["SRC_BOSCH_EDC7C32"], "verificationStatus": "VERIFIED_SUPPLIER"},
        {"id": "ms_can_term", "titleAr": "مقاومة نهايات شبكة CAN (ISO 11898)", "titleEn": "CAN Bus Termination Resistance", "parameter": "Resistance", "conditionAr": "مفتاح البطارية مفصول تماماً (بدون أي طاقة!)", "minExpected": 55.0, "maxExpected": 65.0, "unit": "Ω", "referencePointAr": "بين CAN High و CAN Low", "safetyWarningAr": "تحذير حرج: افصل البطارية قبل قياس المقاومة لتفادي تلف الأفوميتر أو العقل.", "applicableEngineIds": [], "applicableModuleIds": ["ecu_edc7c32", "ecu_ffr", "ecu_ptm", "ecu_zbr2"], "sourceRefs": ["SRC_ISO_11898"], "verificationStatus": "VERIFIED_OEM"},
        {"id": "ms_sensor_5v", "titleAr": "جهد التغذية المرجعي للحساسات (5V Reference)", "titleEn": "5V Sensor Reference Voltage", "parameter": "Voltage", "conditionAr": "الكونتاك ON، القياس بين خط 5V وأرضي الحساس", "minExpected": 4.9, "maxExpected": 5.1, "unit": "V", "referencePointAr": "أرضي الحساس المرجعي من EDC", "safetyWarningAr": "أي قصر في أحد الحساسات قد يسقط خط 5V المشترك.", "applicableEngineIds": ["eng_d2066_e4", "eng_d2676_e5"], "applicableModuleIds": ["ecu_edc7c32", "ecu_edc17cv42"], "sourceRefs": ["SRC_BOSCH_EDC7C32"], "verificationStatus": "VERIFIED_SUPPLIER"},
        {"id": "ms_rail_idle", "titleAr": "ضغط مسطرة الوقود عند السلو (D2066/D2676)", "titleEn": "Common Rail Pressure at Idle", "parameter": "Pressure", "conditionAr": "المحرك يعمل عند السلو ودرجة حرارة تشغيل طبيعية", "minExpected": 320.0, "maxExpected": 480.0, "unit": "bar", "referencePointAr": "قراءة جهاز التشخيص Live Data", "safetyWarningAr": "خطر ضغط عالٍ قاتل — لا تفتح مواسير الضغط العالي.", "applicableEngineIds": ["eng_d2066_e4", "eng_d2676_e5"], "applicableModuleIds": ["ecu_edc7c32"], "sourceRefs": ["SRC_MAN_D20_D26_SPEC"], "verificationStatus": "VERIFIED_SUPPLIER"}
    ]


def build_fmi_definitions():
    # Complete SAE J1939-73 FMI 0..31 definitions in Arabic & English
    items = [
        (0, "بيانات صالحة ولكن أعلى من نطاق التشغيل الطبيعي (الأشد خطورة)", "Data Valid But Above Normal Operational Range - Most Severe", "القيمة تجاوزت الحد الأقصى المسموح به بشكل حرج."),
        (1, "بيانات صالحة ولكن أقل من نطاق التشغيل الطبيعي (الأشد خطورة)", "Data Valid But Below Normal Operational Range - Most Severe", "القيمة انخفضت عن الحد الأدنى المسموح به بشكل حرج (مثل هبوط ضغط الوقود أو الزيت)."),
        (2, "بيانات متقطعة أو غير منتظمة أو غير منطقية", "Data Erratic, Intermittent Or Incorrect", "إشارة متذبذبة أو غير معقولة مقارنة بحساسات أخرى (Plausibility)."),
        (3, "جهد أعلى من الطبيعي أو قصر مع المصدر الموجب (+)", "Voltage Above Normal, Or Shorted To High Source", "الجهد مرتفع (مثلاً >4.8V في حساس 5V) — غالباً قصر مع الموجب أو قطع خط الأرضي."),
        (4, "جهد أقل من الطبيعي أو قصر مع الأرضي (-)", "Voltage Below Normal, Or Shorted To Low Source", "الجهد منخفض جداً (~0V) — غالباً قصر مع الأرضي أو فقدان التغذية."),
        (5, "تيار أقل من الطبيعي أو دائرة مفتوحة (قطع سلك)", "Current Below Normal Or Open Circuit", "قطع في السلك أو فصل الفيشة أو تلف ملف المشغل."),
        (6, "تيار أعلى من الطبيعي أو دائرة مؤرضة (قصر)", "Current Above Normal Or Grounded Circuit", "سحب تيار مفرط أو قصر في المشغل أو الضفيرة."),
        (7, "النظام الميكانيكي لا يستجيب أو خارج الضبط", "Mechanical System Not Responding Or Out Of Adjustment", "مشكلة ميكانيكية (صمام عالق، تيبس VGT، تسريب هواء أو راجع بخاخات)."),
        (8, "تردد أو عرض نبضة أو فترة غير طبيعية", "Abnormal Frequency Or Pulse Width Or Period", "تشوه في إشارة PWM أو تردد حساس السرعة/الكرنك."),
        (9, "معدل تحديث غير طبيعي (تأخر/فقدان رسالة CAN)", "Abnormal Update Rate", "توقف وصول حزم CAN من وحدة أخرى (مثل T-CAN بين EDC وFFR)."),
        (10, "معدل تغير غير طبيعي", "Abnormal Rate Of Change", "تغير مفاجئ غير منطقي أو تسريب سريع في الضغط (مثل SPN 03779-10)."),
        (11, "السبب الجذري غير معروف", "Root Cause Not Known", "عطل مركب يتطلب فحص الأكواد المصاحبة."),
        (12, "مكوّن أو جهاز ذكي تالف", "Bad Intelligent Device Or Component", "خلل داخلي في وحدة ذكية أو حساس CAN (بعد التأكد من التغذية والأرضي)."),
        (13, "خارج المعايرة (يحتاج برمجة/تعليم)", "Out Of Calibration", "يتطلب إعادة معايرة (مثل الدبرياج أو ECAS أو VGT)."),
        (14, "تعليمات خاصة", "Special Instructions", "تحقق من وصف الكود الخاص بـ MAN-cats."),
        (15, "بيانات أعلى من الطبيعي — أقل خطورة (تحذير مبكر)", "Data Valid But Above Normal - Least Severe", "ارتفاع طفيف عن الطبيعي."),
        (16, "بيانات أعلى من الطبيعي — خطورة متوسطة", "Data Valid But Above Normal - Moderately Severe", "ارتفاع متوسط يتطلب الفحص."),
        (17, "بيانات أقل من الطبيعي — أقل خطورة", "Data Valid But Below Normal - Least Severe", "انخفاض طفيف عن الطبيعي."),
        (18, "بيانات أقل من الطبيعي — خطورة متوسطة", "Data Valid But Below Normal - Moderately Severe", "انخفاض متوسط يتطلب الفحص."),
        (19, "بيانات شبكة CAN المستقبلة بها خطأ", "Received Network Data In Error", "الوحدة المرسلة تبث إشارة خطأ عبر CAN — افحص الوحدة المرسلة أولاً!"),
        (20, "بيانات منحرفة للأعلى (Data Drifted High)", "Data Drifted High", "انحراف القراءة نحو الأعلى."),
        (21, "بيانات منحرفة للأسفل (Data Drifted Low)", "Data Drifted Low", "انحراف القراءة نحو الأسفل."),
        (31, "الحالة موجودة (Condition Exists)", "Condition Exists", "حدث شرط العطل المحدد في الكود.")
    ]
    return [{"fmi": f, "titleAr": ar, "titleEn": en, "electricalMeaningAr": em} for f, ar, en, em in items]
