#!/usr/bin/env python3
import re
import subprocess
import sys


VERSION = re.compile(
    r"^[vV]?(0|[1-9]\d*)\.(0|[1-9]\d*)\.(0|[1-9]\d*)"
    r"(?:-[0-9A-Za-z.-]+)?(?:\+[0-9A-Za-z.-]+)?$"
)
MAIN_RELEASE = re.compile(r"^V\d+\.\d+\.\d+-[0-9a-f]{7,40}$")


def git(*args):
    return subprocess.check_output(["git", *args], text=True).strip()


def release_version(commit, tags, tag_commit, short_commit):
    existing = [
        tag for tag in tags if MAIN_RELEASE.fullmatch(tag) and tag_commit(tag) == commit
    ]
    if existing:
        return max(existing, key=lambda tag: tuple(map(int, VERSION.fullmatch(tag).groups())))

    versions = [
        tuple(map(int, match.groups()))
        for tag in tags
        if (match := VERSION.fullmatch(tag))
    ]
    if not versions:
        raise ValueError("No semantic-version tags found; create an initial version tag first.")
    major, minor, patch = max(versions)
    return f"V{major}.{minor}.{patch + 1}-{short_commit}"


def main():
    if len(sys.argv) != 2:
        raise SystemExit("Usage: main_release_version.py <commit>")
    commit = git("rev-parse", "--verify", f"{sys.argv[1]}^{{commit}}")
    tags = git("tag", "--list").splitlines()
    try:
        version = release_version(
            commit,
            tags,
            lambda tag: git("rev-list", "-n", "1", tag),
            git("rev-parse", "--short=7", commit),
        )
    except ValueError as error:
        raise SystemExit(str(error)) from error
    print(version)


if __name__ == "__main__":
    main()
