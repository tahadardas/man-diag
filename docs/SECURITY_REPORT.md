# Security report
- Manifest: no INTERNET permission added; CI step checks merged manifest (not executed locally).
- Removed google-services and secrets Gradle plugins; signing only from env keystore, no keys committed.
- Pack import: path whitelist, size/entry limits, SHA-256 checksums, schema 2.x; untrusted packs clamped to REFERENCE_ONLY. Signature verification NOT implemented (no trusted keys).
- Backup restore read bounded to 50 MB.
- Not run: dependency audit, static analysis, manual penetration test.
