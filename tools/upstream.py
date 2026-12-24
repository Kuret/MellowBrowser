"""Read stable GeckoView metadata or stage Zen Sync modules for a disposable test."""
import argparse
import json
from pathlib import Path
import re
from urllib.request import Request, urlopen
import xml.etree.ElementTree as ET

PIN = "77ebce8eda35a5ee6ce422364bdb8511f6cca5fe"
REPO = "zen-browser/desktop"
MAVEN = "https://maven.mozilla.org/maven2/org/mozilla/geckoview/geckoview-omni"


def get(url):
    request = Request(url, headers={"User-Agent": "MellowBrowser-compatibility"})
    with urlopen(request, timeout=30) as response:
        data = response.read(4 * 1024 * 1024 + 1)
    if len(data) > 4 * 1024 * 1024:
        raise ValueError("Unexpected upstream file size")
    return data


def stable(metadata):
    releases = [
        v.text for v in ET.fromstring(metadata).findall("./versioning/versions/version")
        if re.fullmatch(r"[0-9]+\.[0-9]+\.[0-9]{14}", v.text or "")
    ]
    return max(releases, key=lambda version: tuple(int(n) for n in version.split(".")))


def gecko():
    build = Path("app/build.gradle.kts").read_text()
    pinned, = re.findall(r'org.mozilla.geckoview:geckoview-omni:([0-9.]+)"', build)
    latest = stable(get(f"{MAVEN}/maven-metadata.xml"))
    print(f"GeckoView pinned {pinned}, latest stable {latest}")
    notices = Path("THIRD_PARTY_NOTICES.md").read_text()
    for artifact, version in re.findall(r'org.mozilla.[a-z]+:([a-z0-9_-]+):([0-9.]+)"', build):
        if version not in notices or version.split(".")[0] != pinned.split(".")[0]:
            raise SystemExit(f"Check the Mozilla version and source notice for {artifact} {version}")
    if pinned != latest:
        raise SystemExit("Review the stable GeckoView release with Application Services and Android Components.")


def stage(destination, latest):
    ref = PIN
    if latest:
        tag = json.loads(get(f"https://api.github.com/repos/{REPO}/releases/latest"))["tag_name"]
        if not re.fullmatch(r"[a-zA-Z0-9._-]{1,60}", tag):
            raise ValueError("Unexpected Zen tag")
        ref = json.loads(get(f"https://api.github.com/repos/{REPO}/commits/{tag}"))["sha"]
        if not re.fullmatch("[a-f0-9]{40}", ref):
            raise ValueError("Unexpected Zen revision")
        print(f"Latest Zen release {tag}")
    print(f"Comparing Mellow with Zen {ref}")
    folder = destination / "src/zen/sync"
    folder.mkdir(parents=True, exist_ok=True)
    for name in ("ZenSpacesSync", "ZenSpacesSyncModel", "ZenSpacesSyncApplier"):
        file = f"{name}.sys.mjs"
        body = get(f"https://raw.githubusercontent.com/{REPO}/{ref}/src/zen/sync/{file}")
        if name == "ZenSpacesSync" and not re.search(rb"get version\(\)\s*\{\s*return 3;", body):
            raise SystemExit("Zen changed its Spaces Sync version. Review the protocol before uploading.")
        (folder / file).write_bytes(body)


if __name__ == "__main__":
    options = argparse.ArgumentParser()
    options.add_argument("target", choices=("gecko", "pinned", "latest"))
    options.add_argument("directory", nargs="?", type=Path)
    args = options.parse_args()
    if args.target == "gecko":
        gecko()
    else:
        if not args.directory:
            options.error("Specify a disposable checkout directory")
        stage(args.directory, args.target == "latest")
