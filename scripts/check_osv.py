#!/usr/bin/env python3
"""Query OSV for known vulnerabilities in direct Gradle dependencies."""
import json
import pathlib
import re
import sys
import urllib.request

ROOT = pathlib.Path(__file__).resolve().parent.parent
DEP_RE = re.compile(r'implementation\("([^:]+):([^:]+):([^"]+)"\)')


def dependencies():
    text = (ROOT / "app" / "build.gradle.kts").read_text(encoding="utf-8")
    return DEP_RE.findall(text)


def query(group, artifact, version):
    body = json.dumps({
        "package": {"ecosystem": "Maven", "name": f"{group}:{artifact}"},
        "version": version,
    }).encode()
    request = urllib.request.Request(
        "https://api.osv.dev/v1/query",
        data=body,
        headers={"Content-Type": "application/json"},
    )
    with urllib.request.urlopen(request, timeout=30) as response:
        return json.load(response).get("vulns", [])


def main():
    failed = False
    deps = dependencies()
    if not deps:
        print("No dependencies parsed from app/build.gradle.kts", file=sys.stderr)
        return 2
    for group, artifact, version in deps:
        vulns = query(group, artifact, version)
        if vulns:
            failed = True
            ids = ", ".join(v.get("id", "?") for v in vulns)
            print(f"VULNERABLE {group}:{artifact}:{version} -> {ids}")
        else:
            print(f"ok {group}:{artifact}:{version}")
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main())
