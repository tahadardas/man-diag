# Performance (measured, pure JVM, synthetic data, one run, this container)
Source: `PerformanceBenchmarkTest` -> `build/perf-results.txt`.
| Records | Index build | Exact lookup | Parse 200 rows | Analyse 200 rows |
|---|---|---|---|---|
| 10,000 | 25.9 ms | 0.020 ms | 39.0 ms | 24.0 ms |
| 50,000 | 93.9 ms | 0.016 ms | 82.2 ms | 22.1 ms |
NOT measured: Room/SQLite/FTS queries, UI, cold start, RAM, real device. No FTS or indexes were added to Room.
