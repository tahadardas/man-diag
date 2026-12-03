# Bug fix report
| Area | Defect (baseline) | Fix |
|---|---|---|
| Matching | first catalog entry by code/module; FMI fallback; EDC variants mixed | context-ladder matcher, FMI_MISMATCH = definition only |
| Parser | years/measurements parsed as codes; default ACTIVE status; short codes dropped | strict token rules, UNKNOWN default, review list |
| Engine | stored faults triggered rules; keyword-based confidence | status filter, structured measurement outcome |
| Wiring | merged pins/net classes; hypothesis shown as verified | pin-scoped nets, verified requires OEM/SUPPLIER source |
| Safety | default battery-ground reference in pin UI | gate with no default |
| KB | claimed VERIFIED_* without document/page | `sanitizeProvenance` downgrades; shipped KB: 0 VERIFIED |
| KB | FFR 03063 / EBS 03200 wrong meanings | replaced per-module records (UNVERIFIED) |
| Pack import | non-atomic commit, no limits | whitelist, limits, SHA-256, transactional commit (uncompiled) |
| Sensors | default pressure image for any sensor | nullable drawable + placeholder (uncompiled) |
