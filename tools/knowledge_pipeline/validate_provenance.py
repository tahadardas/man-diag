#!/usr/bin/env python3
"""Fails (exit 1) when any record claims VERIFIED_OEM / VERIFIED_SUPPLIER without a verifiable source,
or when composite fault keys / ids are duplicated."""
import sys
from collections import Counter
from common import SAFE, load_bundle, verifiable_ids


def main() -> int:
    b = load_bundle()
    ok = verifiable_ids(b)
    problems = []

    def check(kind, items, idf, refsf=lambda x: x.get("sourceRefs", [])):
        for x in items:
            if x.get("verificationStatus") in SAFE and not any(r in ok for r in refsf(x)):
                problems.append(f"{kind} {idf(x)} claims {x['verificationStatus']} without a verifiable source")

    check("FaultCode", b["faultCodes"], lambda x: x["id"])
    check("Sensor", b["sensors"], lambda x: x["id"])
    check("ControlUnit", b["controlUnits"], lambda x: x["id"])
    for c in b["connectors"]:
        check("Connector", [c], lambda x: x["id"])
        check("Pin", c["pins"], lambda x: x["id"])
    for d in b["diagrams"]:
        check("Diagram", [d], lambda x: x["id"])
        check("Edge", d["edges"], lambda x: x["id"], lambda e, d=d: e.get("sourceRefs") or d.get("sourceRefs", []))
    check("MeasurementSpec", b["measurementSpecs"], lambda x: x["id"])

    keys = Counter(tuple(sorted(f["key"].items(), key=lambda kv: kv[0])) for f in b["faultCodes"])
    for k, n in keys.items():
        if n > 1:
            problems.append(f"duplicate composite fault key {dict(k)}")
    ids = Counter(f["id"] for f in b["faultCodes"])
    problems += [f"duplicate fault id {i}" for i, n in ids.items() if n > 1]

    for p in problems:
        print("PROBLEM:", p)
    print(f"provenance check: {len(problems)} problem(s); verifiable sources: {sorted(ok) or 'none'}")
    return 1 if problems else 0


if __name__ == "__main__":
    sys.exit(main())
