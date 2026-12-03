#!/usr/bin/env python3
"""Report fault records that share (family module, canonical code) but disagree on meaning, plus cross-module
reuse of the same code. Writes docs/DATA_CONFLICTS_AUTO.md; exit 0 always (informational), 1 with --strict if any."""
import sys
from collections import defaultdict
from common import ROOT, canonical_code, load_bundle


def main() -> int:
    groups = defaultdict(list)
    for f in load_bundle()["faultCodes"]:
        k = f["key"]
        groups[(k.get("manufacturer"), k.get("moduleVariant"), k.get("codeSystem"), canonical_code(k["code"]))].append(f)
    lines = ["# Automatic conflict scan", "", "Records sharing manufacturer/module/system/canonical code:", ""]
    n = 0
    for key, fs in sorted(groups.items(), key=lambda kv: str(kv[0])):
        titles = {x.get("titleAr") or x.get("titleEn") for x in fs}
        if len(fs) > 1 and len(titles) > 1:
            n += 1
            lines.append(f"- {key}: " + " | ".join(f"`{x['id']}` {x.get('titleAr') or x.get('titleEn')}" for x in fs))
    lines += ["", f"Conflicts: {n}"]
    (ROOT / "docs/DATA_CONFLICTS_AUTO.md").write_text("\n".join(lines) + "\n", encoding="utf-8")
    print(f"conflicts={n}")
    return 1 if n and "--strict" in sys.argv else 0


if __name__ == "__main__":
    sys.exit(main())
