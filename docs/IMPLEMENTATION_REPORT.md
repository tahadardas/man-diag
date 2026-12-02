# Implementation report (branch `feature/man-diagnostic-production-hardening`, baseline 2f133a0)

## Done and verified (pure-Kotlin core, JVM harness: 75 tests, 0 failures)
- Phase 2 context-aware matching: `FaultMatcher`, `FaultLookupContext`, `FaultMatchQuality`, `ModuleAliasRegistry`; no `firstOrNull` fallback, no FMI fallback, EDC7C3/EDC7C32/EDC17 not mixed; indexed lookup (`FaultCatalogIndex`).
- Phase 3 parser: short codes, year rejection, UNKNOWN default status, canonical code, needs-review/unparsed lists, OCR O/I/L fix with note, module header carry-over.
- Phase 4 engine: stored faults never trigger current-fault rules; linked required conditions (ANY/ALL); structured measurements; codes alone never reach STRONG_EVIDENCE; safety priority separate from confidence.
- Phase 5 wiring: pin-level union-find graph; verified vs reference-hypothesis separation.
- Phase 6 `TechnicalSafetyGate`: no default battery ground; resistance-on-live-circuit and voltage-injection blocked.
- Phase 10–12: alias registry; expanded `FaultCodeEntry` (default UNVERIFIED); FFR 03063, 03200/03201, EDC 03779/03929 corrected per the brief (records UNVERIFIED, no invented steps/values).
- Phase 13 regression: 29-code TGS/D2066 case and high-fuel-consumption case produce hypotheses, not a verdict.
- Phase 17–19 validator, RFC4180 CSV, Pack v2 inspector, merge policy (base wins, untrusted clamped to REFERENCE_ONLY).
- Phase 21 `DiagnosticSessionCoordinator` (core, with tests).
- Phase 27 gradle wrapper, CI workflow, no google-services/secrets plugins, keystore-optional signing.
- Pipeline (partial): `tools/knowledge_pipeline/{common,validate_provenance,coverage_report,register_source,discover_sources,normalize_fault_codes,extract_pdf_tables}.py`.

## Done but NOT compiled (no Android SDK reachable)
`KnowledgePackManager` (transactional overlay commit), `ManDiagnosticRepository` (sanitize on load, bounded backup read), `PinoutAndEcuScreen`, `InteractiveSensorVisualizer` (no default image), `ManAppViewModel` (context-aware row matching). Treat as unverified until `./gradlew assembleDebug` succeeds.

## Not done
Extraction from MAN PDFs (sources unreachable; see MISSING_SOURCES.md); remaining pipeline scripts (parse_man_sd812/edc7/edc17/ffr, normalize_sensors/pinouts, detect_conflicts, build_knowledge_pack, regression_validation); sensor/pinout expansion and real images; Room FTS/indexes/migrations/exportSchema; Backup v2; ViewModel migration to the session coordinator (`autoSaveDraftSession` still skips empty tables); guided-diagnosis graph UI, batch-screen export/compare, ECU/sensor page redesign; Android unit/instrumented tests; APK build; offline/airplane test; pack signature verification; SD812c data.

## Known limitations
FAMILY_REFERENCE_ONLY matches still allow diagnostics (with warning); rule `requiredModuleCodes` are family-level; CAN rule is module-less.
