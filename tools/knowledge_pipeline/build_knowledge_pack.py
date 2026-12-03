"""Builds the bundled knowledge base from the split JSON files (the canonical source form).

Usage:  python tools/knowledge_pipeline/build_knowledge_pack.py [--check]
"""
import argparse
import hashlib
import json
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from validate_provenance import find_unjustified_claims  # noqa: E402

ROOT = Path(__file__).resolve().parents[2]
KB = ROOT / "knowledge-base"
BUNDLE = ROOT / "app/src/main/assets/knowledge-base/man_kb_bundle.json"

SECTIONS = {
    "sources": "sources/sources.json",
    "trucks": "trucks/trucks.json",
    "engines": "engines/engines.json",
    "sensors": "sensors/sensors.json",
    "controlUnits": "control_units/control_units.json",
    "connectors": "connectors/connectors.json",
    "faultCodes": "fault_codes/fault_codes.json",
    "fmiDefinitions": "fault_codes/fmi_j1939.json",
    "diagnosticRules": "diagnostic_rules/rules.json",
    "diagnosticTrees": "diagnostic_trees/trees.json",
    "symptoms": "symptoms/symptoms.json",
    "diagrams": "wiring/diagrams.json",
    "measurementSpecs": "measurement_specs/specs.json",
}


def build():
    data = {name: json.loads((KB / rel).read_text(encoding="utf-8")) for name, rel in SECTIONS.items()}
    problems = find_unjustified_claims(data)
    if problems:
        raise SystemExit("unjustified verification claims:\n" + "\n".join(problems[:40]))
    manifest = json.loads((KB / "manifest.json").read_text(encoding="utf-8"))
    manifest["version"] = "1.1.0"
    manifest["coverage"] = {
        "trucksCount": len(data["trucks"]), "enginesCount": len(data["engines"]),
        "controlUnitsCount": len(data["controlUnits"]), "connectorsCount": len(data["connectors"]),
        "pinsCount": sum(len(c["pins"]) for c in data["connectors"]),
        "sensorsCount": len(data["sensors"]), "faultCodesCount": len(data["faultCodes"]),
        "diagnosticRulesCount": len(data["diagnosticRules"]), "diagnosticTreesCount": len(data["diagnosticTrees"]),
        "symptomsCount": len(data["symptoms"]), "diagramsCount": len(data["diagrams"]),
    }
    manifest["sha256Checksums"] = {
        rel: hashlib.sha256((KB / rel).read_bytes().replace(b"\r\n", b"\n")).hexdigest() for rel in SECTIONS.values()
    }
    bundle = {"manifest": manifest, **data, "assets": []}
    return manifest, json.dumps(bundle, ensure_ascii=False, separators=(",", ":")) + "\n"


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--check", action="store_true", help="fail if the committed bundle is stale")
    args = parser.parse_args()
    manifest, text = build()
    if args.check:
        if BUNDLE.read_text(encoding="utf-8") != text:
            raise SystemExit("bundle is out of date; run build_knowledge_pack.py")
        print("bundle is up to date")
        return
    (KB / "manifest.json").write_text(json.dumps(manifest, ensure_ascii=False, indent=2) + "\n", encoding="utf-8", newline="\n")
    BUNDLE.write_text(text, encoding="utf-8", newline="\n")
    print(manifest["coverage"])


if __name__ == "__main__":
    main()
