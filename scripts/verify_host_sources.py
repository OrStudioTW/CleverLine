"""Reproduce the pinned APK source profiles used to recover overridden version codes."""
import argparse
import hashlib
import json
import re
import zipfile
from pathlib import Path


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--samples-dir", type=Path, default=Path("work/samples"))
    parser.add_argument("--output", type=Path, required=True)
    args = parser.parse_args()
    source = Path("app/src/main/kotlin/tw/orstudio/cleverline/HostBuild.kt").read_text(encoding="utf-8")
    profiles = dict(re.findall(r'"([0-9a-f]{64})"\s+to\s+"([0-9./]+)"', source))
    assert len(profiles) == 4, "Expected the four pinned source profiles"
    results = []
    for identity in sorted(profiles.values()):
        version = identity.split("/")[0]
        path = args.samples_dir / f"line-{version}" / "base.apk"
        with zipfile.ZipFile(path) as apk:
            entries = sorted((i for i in apk.infolist() if
                              i.filename in ("AndroidManifest.xml", "resources.arsc") or
                              re.fullmatch(r"classes(?:[0-9]+)?\.dex", i.filename)),
                             key=lambda i: i.filename)
            assert len({i.filename for i in entries}) == len(entries), "Duplicate source entry"
            catalog = "".join(f"{i.filename}:{i.file_size}:{i.CRC}\n" for i in entries)
        fingerprint = hashlib.sha256(catalog.encode("utf-8")).hexdigest()
        assert profiles.get(fingerprint) == identity, f"Source profile mismatch: {identity}"
        results.append({"identity": identity, "path": str(path), "entries": len(entries),
                        "sourceFingerprint": fingerprint, "result": "PASS"})
    args.output.parent.mkdir(parents=True, exist_ok=True)
    args.output.write_text(json.dumps({"algorithm": "SHA256(sorted name:size:crc LF catalog of manifest/resources.arsc/root classes*.dex)",
                                      "cases": results,
                                      "boundary": "Compatibility profile of signed APK ZIP metadata; not a cryptographic APK integrity check or device execution."},
                                     ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(f"PASS: {len(results)} pinned source profiles")


if __name__ == "__main__":
    main()
