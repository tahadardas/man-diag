#!/usr/bin/env python3
"""
Builds and validates the offline MAN Diagnostic Pro JSON Knowledge Base.
Outputs:
  1. Modular /knowledge-base/ directory tree (manifest, schemas, split domain JSON files)
  2. Compiled /app/src/main/assets/knowledge-base/man_kb_bundle.json for fast Android offline loading
"""
import hashlib
import json
import os
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(Path(__file__).resolve().parent))

from kb_data_part1 import (
    build_control_units_and_connectors,
    build_engines,
    build_sources,
    build_trucks,
    build_wiring_diagrams,
)
from kb_data_part2 import build_fmi_definitions, build_measurement_specs, build_sensors
import kb_corrections
from kb_data_part3 import (
    build_diagnostic_rules,
    build_diagnostic_trees,
    build_fault_codes,
    build_symptoms,
)


def sha256_bytes(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def write_json(path: Path, obj) -> str:
    path.parent.mkdir(parents=True, exist_ok=True)
    raw = json.dumps(obj, ensure_ascii=False, indent=2).encode("utf-8")
    path.write_bytes(raw)
    return sha256_bytes(raw)


def main():
    sources = build_sources()
    trucks = build_trucks()
    engines = build_engines()
    control_units, connectors = build_control_units_and_connectors()
    diagrams = build_wiring_diagrams()
    sensors = build_sensors()
    measurement_specs = build_measurement_specs()
    fmi_definitions = build_fmi_definitions()
    fault_codes = build_fault_codes()
    diagnostic_rules = build_diagnostic_rules()
    diagnostic_trees = build_diagnostic_trees()
    symptoms = build_symptoms()
    fault_codes, sources = kb_corrections.apply(fault_codes, sources)
    ok_sources = {x["sourceId"] for x in sources if kb_corrections.is_verifiable_source(x)}
    for coll in (fault_codes, sensors, control_units, measurement_specs, diagnostic_rules, diagnostic_trees):
        kb_corrections.downgrade_unverifiable(coll, ok_sources)
    for c in connectors:
        kb_corrections.downgrade_unverifiable([c], ok_sources)
        kb_corrections.downgrade_unverifiable(c["pins"], ok_sources)
    for d in diagrams:
        kb_corrections.downgrade_unverifiable([d], ok_sources)
        kb_corrections.downgrade_unverifiable(d["edges"], ok_sources, fallback_refs=d.get("sourceRefs", []))

    # Referential validation
    ecu_ids = {u["id"] for u in control_units}
    for conn in connectors:
        assert conn["moduleVariantId"] in ecu_ids, f"Orphan connector: {conn['id']}"
        for p in conn["pins"]:
            assert p["moduleVariantId"] == conn["moduleVariantId"], f"Pin mismatch: {p['id']}"

    total_pins = sum(len(c["pins"]) for c in connectors)
    kb_dir = ROOT / "knowledge-base"

    sections = {
        "sources/sources.json": sources,
        "trucks/trucks.json": trucks,
        "engines/engines.json": engines,
        "sensors/sensors.json": sensors,
        "control_units/control_units.json": control_units,
        "connectors/connectors.json": connectors,
        "pinouts/pinouts.json": [p for c in connectors for p in c["pins"]],
        "fault_codes/fault_codes.json": fault_codes,
        "fault_codes/fmi_j1939.json": fmi_definitions,
        "diagnostic_rules/rules.json": diagnostic_rules,
        "diagnostic_trees/trees.json": diagnostic_trees,
        "symptoms/symptoms.json": symptoms,
        "wiring/diagrams.json": diagrams,
        "measurement_specs/specs.json": measurement_specs,
    }

    checksums = {}
    for rel, data in sections.items():
        checksums[rel] = write_json(kb_dir / rel, data)

    # Write manufacturers & JSON Schemas
    manufacturers = [
        {"id": "MAN", "name": "MAN Truck & Bus SE", "role": "OEM Vehicle & Engine Manufacturer"},
        {"id": "BOSCH", "name": "Robert Bosch GmbH", "role": "EDC7 / EDC17 / Common Rail / Denoxtronic"},
        {"id": "ZF", "name": "ZF Friedrichshafen AG", "role": "AS-Tronic / TraXon / Intarder / WABCO"},
        {"id": "WABCO", "name": "WABCO (ZF)", "role": "EBS / ABS / ECAS"},
        {"id": "KNORR", "name": "Knorr-Bremse", "role": "Braking & Air Processing Systems"},
        {"id": "CONTINENTAL", "name": "Continental / VDO", "role": "Instrument Cluster / Tachograph / Sensors"},
    ]
    checksums["manufacturers.json"] = write_json(kb_dir / "manufacturers.json", manufacturers)

    pin_schema = {
        "$schema": "https://json-schema.org/draft/2020-12/schema",
        "title": "MAN PinSpec Schema",
        "type": "object",
        "required": ["id", "verificationStatus", "sourceRefs"],
        "properties": {
            "id": {"type": "string"},
            "moduleVariantId": {"type": ["string", "null"]},
            "connectorId": {"type": ["string", "null"]},
            "pinNumber": {"type": ["string", "null"]},
            "verificationStatus": {
                "type": "string",
                "enum": ["VERIFIED_OEM", "VERIFIED_SUPPLIER", "VERIFIED_WORKSHOP", "REFERENCE_ONLY", "UNVERIFIED", "CONFLICTING", "MISSING"]
            },
            "sourceRefs": {"type": "array", "items": {"type": "string"}}
        }
    }
    write_json(kb_dir / "schemas/pin.schema.json", pin_schema)

    manifest = {
        "packId": "man-core-kb-ar-2026.1",
        "schemaVersion": "1.0.0",
        "version": "1.0.0",
        "manufacturer": "MAN Truck & Bus SE",
        "titleAr": "الموسوعة الأساسية المدمجة لشاحنات MAN (TGA / TGS / TGX / TGL / TGM / NTG)",
        "createdAt": "2026-11-30T00:00:00Z",
        "coverage": {
            "trucksCount": len(trucks),
            "enginesCount": len(engines),
            "controlUnitsCount": len(control_units),
            "connectorsCount": len(connectors),
            "pinsCount": total_pins,
            "sensorsCount": len(sensors),
            "faultCodesCount": len(fault_codes),
            "diagnosticRulesCount": len(diagnostic_rules),
            "diagnosticTreesCount": len(diagnostic_trees),
            "symptomsCount": len(symptoms),
            "diagramsCount": len(diagrams),
        },
        "sha256Checksums": checksums,
        "sourceManifestIds": [s["sourceId"] for s in sources],
    }
    write_json(kb_dir / "manifest.json", manifest)

    bundle = {
        "manifest": manifest,
        "sources": sources,
        "trucks": trucks,
        "engines": engines,
        "sensors": sensors,
        "controlUnits": control_units,
        "connectors": connectors,
        "faultCodes": fault_codes,
        "fmiDefinitions": fmi_definitions,
        "diagnosticRules": diagnostic_rules,
        "diagnosticTrees": diagnostic_trees,
        "symptoms": symptoms,
        "diagrams": diagrams,
        "measurementSpecs": measurement_specs,
        "assets": [],
    }

    asset_out = ROOT / "app/src/main/assets/knowledge-base/man_kb_bundle.json"
    bundle_sha = write_json(asset_out, bundle)
    print(f"OK: Built KB bundle ({asset_out}) SHA-256={bundle_sha[:16]}...")
    print(json.dumps(manifest["coverage"], indent=2))


if __name__ == "__main__":
    main()
