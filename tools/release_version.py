#!/usr/bin/env python3
"""Derive the next release version from git tags and commit subjects.

Bump rules (non-merge commits since the latest `vX.Y.Z` tag):
  breaking (`type!:` or a `BREAKING CHANGE` footer) -> major
  `feat:`                                           -> minor
  anything else                                     -> patch
An optional `wo-<id>: ` prefix is ignored. Without a tag the first release is 0.1.0.
Prints `key=value` lines for $GITHUB_OUTPUT.
"""
import argparse
import re
import subprocess
import sys

TAG = re.compile(r"^v(\d+)\.(\d+)\.(\d+)$")
SUBJECT = re.compile(r"^(?:wo-[\w.-]+: )?(\w+)(?:\([^)]*\))?(!)?: ")
FIRST = (0, 1, 0)
LEVELS = ("patch", "minor", "major")


def git(*args):
    return subprocess.check_output(["git", *args], text=True)


def latest_tag():
    tags = [(tuple(map(int, m.groups())), t) for t in git("tag", "--list", "v*").split()
            if (m := TAG.match(t))]
    return max(tags, default=None)


def commit_bump(subject, body):
    m = SUBJECT.match(subject)
    if (m and m.group(2)) or re.search(r"^BREAKING[ -]CHANGE:", body, re.M):
        return "major"
    return "minor" if m and m.group(1) == "feat" else "patch"


def auto_bump(commits):
    return max((commit_bump(s, b) for s, b in commits), key=LEVELS.index, default=None)


def next_version(base, bump):
    major, minor, patch = base
    if bump == "major":
        return major + 1, 0, 0
    if bump == "minor":
        return major, minor + 1, 0
    return major, minor, patch + 1


def version_code(version):
    major, minor, patch = version
    if minor > 99 or patch > 99:
        raise ValueError("minor and patch must be <= 99 for versionCode")
    return major * 10000 + minor * 100 + patch


def read_commits(since):
    raw = git("log", "--no-merges", "--format=%s%x1f%b%x1e", f"{since}..HEAD" if since else "HEAD")
    return [tuple(part.split("\x1f", 1)) for part in raw.split("\x1e") if part.strip()]


def main(argv=None):
    parser = argparse.ArgumentParser()
    parser.add_argument("--bump", choices=("auto", *LEVELS), default="auto")
    args = parser.parse_args(argv)
    tag = latest_tag()
    commits = read_commits(tag[1] if tag else None)
    if tag and not commits:
        sys.exit(f"No commits since {tag[1]}; nothing to release")
    if tag:
        bump = args.bump if args.bump != "auto" else auto_bump(commits)
        version = next_version(tag[0], bump)
    else:
        bump, version = "initial", FIRST
    print(f"version={'.'.join(map(str, version))}")
    print(f"version_code={version_code(version)}")
    print(f"previous_tag={tag[1] if tag else ''}")
    print(f"bump={bump}")


if __name__ == "__main__":
    main()
