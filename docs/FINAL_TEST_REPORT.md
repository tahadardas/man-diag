# Final test report
Run: JVM Gradle harness over the pure-Kotlin core, `gradle cleanTest test` — 75 tests, 0 failures, 0 errors (ManCoreUnitTest 8, EngineSafetyTest 20, FaultMatchingTest 10, FaultParserTest 12, PackImportTest 12, SessionAndRegressionTest 12, PerformanceBenchmarkTest 1).
KB: `tools/knowledge_pipeline/validate_provenance.py` exit 0; coverage report regenerated.
NOT run: `assembleDebug`, Android unit tests that need the SDK, Robolectric, instrumented tests, offline/airplane-mode test, any UI test.
