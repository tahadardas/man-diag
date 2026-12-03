"""Mirror of TechnicalSafetyGate's provenance rule, applied while knowledge is being prepared."""
import re

PAGE = re.compile(r"^(?:pp?\.?\s*)?\d+(?:\s*[-–]\s*\d+)?$", re.IGNORECASE)
SHA256 = re.compile(r"^[0-9a-fA-F]{64}$")
STRONG = {"VERIFIED_OEM", "VERIFIED_SUPPLIER"}


def is_verifiable(source):
    if not (source.get("documentNumber") and source.get("documentRevision")):
        return False
    if not PAGE.match((source.get("pageNumber") or "").strip()):
        return False
    if SHA256.match(source.get("documentSha256") or ""):
        return True
    url = (source.get("sourceUrl") or "").strip()
    path = url.split("://", 1)[-1].partition("/")[2].strip("/")
    return url.startswith("https://") and bool(path)


def find_unjustified_claims(data):
    ok = {s["sourceId"] for s in data.get("sources", []) if is_verifiable(s) and s.get("verificationStatus") in STRONG}
    problems = []

    def walk(node, refs, where):
        if isinstance(node, dict):
            refs = node.get("sourceRefs") or refs
            if "sourceId" in node and "sourceTitle" in node:
                refs = [node["sourceId"]]
            if node.get("verificationStatus") in STRONG and not set(refs) & ok:
                problems.append(f"{where}: {node.get('id') or node.get('sourceId') or node.get('ruleId')}")
            for key, value in node.items():
                walk(value, refs, f"{where}.{key}")
        elif isinstance(node, list):
            for value in node:
                walk(value, refs, where)

    for name, section in data.items():
        walk(section, [], name)
    return problems
