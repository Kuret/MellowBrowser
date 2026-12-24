"""Validate Android version fields before Gradle or the signing job runs."""

from dataclasses import dataclass
import os
from pathlib import Path
import re
import subprocess


@dataclass(frozen=True)
class Version:
    name: str
    code: int

    @property
    def number(self):
        return tuple(map(int, self.name.split(".")))

    @classmethod
    def parse(cls, raw):
        match = re.fullmatch(
            r"versionName=((?:0|[1-9]\d*)\.(?:0|[1-9]\d*)\.(?:0|[1-9]\d*))\nversionCode=([1-9]\d*)\n?",
            raw,
            flags=re.ASCII,
        )
        if not match or int(match[2]) > 2_100_000_000:
            raise ValueError("Invalid version.properties")
        return cls(match[1], int(match[2]))


def should_publish(current, released, previous, event, branch, manual):
    if branch != "refs/heads/master" or event not in {"push", "workflow_dispatch"}:
        return False
    if event == "workflow_dispatch" and not manual:
        return False
    if event == "push" and previous == current:
        return False
    for other in (released, previous if event == "push" else None):
        if other and (current.number <= other.number or current.code <= other.code):
            raise ValueError("Increase both versionName and versionCode")
    return True


def git(*args):
    return subprocess.check_output(["git", *args], text=True)


def main():
    current = Version.parse(Path("version.properties").read_text())
    refs = git("tag", "--list", "v*", "--sort=-version:refname").splitlines()
    tag = next((name for name in refs if re.fullmatch(r"v[0-9]+\.[0-9]+\.[0-9]+", name)), None)
    released = Version.parse(git("show", f"{tag}:version.properties")) if tag else None
    if released and f"v{released.name}" != tag:
        raise ValueError("Release tag does not match version.properties")
    before = os.environ.get("BEFORE_SHA", "")
    previous = None
    if before and before != "0" * 40:
        if not re.fullmatch("[0-9a-f]{40}", before):
            raise ValueError("Invalid base revision")
        previous = Version.parse(git("show", f"{before}:version.properties"))
    publish = should_publish(
        current, released, previous, os.environ["GITHUB_EVENT_NAME"],
        os.environ["GITHUB_REF"], os.environ.get("PUBLISH") == "true",
    )
    with open(os.environ["GITHUB_OUTPUT"], "a") as out:
        print(f"name={current.name}", file=out)
        print(f"code={current.code}", file=out)
        print(f"publish={str(publish).lower()}", file=out)


if __name__ == "__main__":
    main()
