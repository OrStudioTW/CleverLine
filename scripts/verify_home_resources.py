"""Check every exact native selector against the original LINE resource table."""
import argparse
import json
import re
import subprocess
from pathlib import Path


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--aapt2", type=Path, required=True)
    parser.add_argument("--sample", type=Path, required=True)
    parser.add_argument("--output", type=Path, default=Path("docs/verification/home-resource-contracts.json"))
    args = parser.parse_args()
    resource_dump = subprocess.run([str(args.aapt2), "dump", "resources", str(args.sample)],
                                   capture_output=True, check=True, encoding="utf-8").stdout
    rules = Path("app/src/main/java/tw/orstudio/cleverline/HomeRules.java").read_text(encoding="utf-8")
    results = []
    for method, resource_type in (("forId", "id"), ("forLayout", "layout")):
        body = rules.split("static HomeFeature " + method, 1)[1].split("\n    }", 1)[0]
        for name in re.findall(r'"([a-z0-9_]+)"', body):
            match = re.search(r"resource (0x[0-9a-f]+) " + resource_type + "/" + re.escape(name) + r"\b", resource_dump)
            if not match:
                raise AssertionError(f"Missing original resource: {resource_type}/{name}")
            results.append({"resource": resource_type + "/" + name, "sampleId": match.group(1)})
    assert results, "No selectors checked"
    result = {"assertionCount": len(results), "selectors": results,
              "boundary": "Resource existence does not prove the active home layout uses this path or that runtime hiding works."}
    args.output.parent.mkdir(parents=True, exist_ok=True)
    args.output.write_text(json.dumps(result, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(f"PASS: {len(results)} exact native selectors exist in original LINE")


if __name__ == "__main__":
    main()
