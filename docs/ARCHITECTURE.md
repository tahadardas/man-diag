# الهندسة المعمارية — MAN Diagnostic Pro

## 1. المبادئ التصميمية
- **100% Offline-First**: جميع قواعد المعرفة والمحركات والبحث وOCR (`com.google.mlkit:text-recognition` المدمج) وتصدير PDF تعمل محلياً على الجهاز دون أي اتصال إنترنت أو خدمات سحابية.
- **عزل النواة المنطقية (Pure Kotlin / KMP-Ready)**: الحزمة `com.example.core.*` خالية تماماً من أي استيراد `android.*`، مما يتيح إعادة استخدام نماذج البيانات، محرك التشخيص، محرك البحث، تتبع المخططات، والمدقق الأمني على أي منصة Kotlin أخرى.
- **الأمانة الفنية الصارمة**: كل سجل يحمل `VerificationStatus` و`sourceRefs`. لا تُخترع أرقام أطراف أو ألوان أسلاك أو نسب مئوية احتمالية؛ كما لا يُفترض اشتراك خط تغذية `5V` أو أرضي إلا بدليل من مخطط موثق عبر `WiringGraphTracer.findSharedCircuit`.

## 2. هيكل الحزم
```text
app/src/main/java/com/example/
├── core/                        # Pure Kotlin (بدون android.*)
│   ├── backup/                  # Backup v2 وخطة الاستعادة
│   ├── pack/                    # طبقات الحزم، الدمج، CSV
│   ├── session/                 # DiagnosticSessionCoordinator
│   ├── ai/                      # واجهات التوسع المستقبلي (DiagnosticAssistantProvider, VehicleTransport)
│   ├── common/                  # TextNormalizer (الأرقام العربية، التشكيل، اقتراح ZPR->ZBR)
│   ├── diagnostic/              # FaultCodeParser, RuleBasedDiagnosticProvider, MultimeterCalculators
│   ├── model/                   # نماذج الشاحنات، المحركات، الحساسات، العقول، Pinout، الأعطال، المخططات، الحزم
│   ├── search/                  # GlobalSearchEngine (ترتيب المطابقة التامة أولاً)
│   ├── validation/              # KnowledgeBaseValidator (تكامل المراجع، حظر Zip Slip و .dex/.jar)
│   └── wiring/                  # WiringGraphTracer (تتبع BFS للدوائر الكهربائية)
├── data/                        # طبقة Android المحلية
│   ├── local/                   # Room Database (v2) + DataStore Preferences
│   ├── ocr/                     # OfflineFaultOcrService (ML Kit Bundled Latin OCR)
│   ├── pack/                    # KnowledgePackManager (SAF JSON/ZIP/PDF/CSV/DBC + SHA-256 + Rollback)
│   ├── report/                  # DiagnosticReportExporter (WhatsApp, JSON, PdfDocument, FileProvider)
│   └── repository/              # ManDiagnosticRepository
├── ui/                          # Theme (IBM Plex Sans Arabic + JetBrains Mono), ViewModel, Shared Components
└── feature/                     # شاشات Jetpack Compose (Dashboard, Diagnostics, Encyclopedia, ControlUnits, Diagrams, Multimeter, ServiceHistory, Settings)
```

## 3. طبقة التخزين والأمان
- **Room**: تخزين ملفات شاحنات الورشة، جلسات التشخيص (مسودات ونهائية)، قاعدة خبرات الورشة المنفصلة، المستندات الفنية، والحزم المثبتة.
- **عزل حزم المعرفة**: تحديث أو استيراد حزمة معرفة جديدة عبر SAF يتم التحقق منه أولاً عبر `KnowledgeBaseValidator` (حظر path traversal `../` والملفات التنفيذية `.dex/.jar/.so` والقواعد البرمجية) ثم تفعيله دون المساس ببيانات الورشة.
- **بدون صلاحيات تخزين واسعة**: يعتمد التطبيق كلياً على Android Photo Picker و Storage Access Framework (SAF) و `FileProvider`.
