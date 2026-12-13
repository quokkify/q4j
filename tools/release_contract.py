#!/usr/bin/env python3
"""Validate Q4J publication and Release Please naming contracts."""
from __future__ import annotations

import json
import re
import subprocess
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
CONFIG = ROOT / ".github/release-please/config.json"
MANIFEST = ROOT / ".github/release-please/manifest.json"
METADATA = ROOT / "gradle/module-metadata.gradle"
MATRICES = ROOT / ".github/workflows/reusable-module-matrices.yml"

SEMVER = r"\d+\.\d+\.\d+(?:-[\w.]+)?(?:\+[-\w.]+)?"
COORDINATE = re.compile(rf"dev\.quokkify:[a-z0-9-]+:{SEMVER}")
BLOCK_START = "x-release-please-start-version"
BLOCK_END = "x-release-please-end"
GLOB_SUFFIX = "/**/README.md"
# A bare "bom" coordinate says nothing about what it is a BOM of, so the BOM keeps the q4j- prefix.
BOM_ARTIFACT_ID = "q4j-bom"
PREFIXED_COORDINATE = re.compile(rf"dev\.quokkify:(?!{re.escape(BOM_ARTIFACT_ID)}(?![\w-]))q4j-")


def prefixed_artifact_ids(artifact_ids: list[str]) -> list[str]:
    """Return the artifact ids that carry the forbidden q4j- prefix."""
    return [value for value in artifact_ids if value.startswith("q4j-") and value != BOM_ARTIFACT_ID]


def prefixed_coordinates(text: str) -> list[str]:
    """Return the forbidden dev.quokkify:q4j- coordinate prefixes found in text."""
    return PREFIXED_COORDINATE.findall(text)


def covered_by_extra_files(path: str, extra_files: list) -> bool:
    for entry in extra_files:
        if not isinstance(entry, dict) or entry.get("type") != "generic":
            continue
        pattern = entry.get("path", "")
        if not entry.get("glob"):
            if pattern == path:
                return True
        elif pattern.endswith(GLOB_SUFFIX):
            prefix = pattern[: -len(GLOB_SUFFIX)] + "/"
            if path.startswith(prefix) and path.endswith("/README.md"):
                return True
    return False


def readme_version_errors(readmes: dict[str, str], version: str, extra_files: list) -> list[str]:
    """Return one message per README coordinate Release Please would not keep current."""
    errors = []
    for path, content in sorted(readmes.items()):
        has_coordinate = COORDINATE.search(content) is not None
        if not has_coordinate and BLOCK_START not in content:
            continue
        if has_coordinate and not covered_by_extra_files(path, extra_files):
            errors.append(f"{path}: not covered by extra-files in the Release Please config")
        block_start = None
        for number, line in enumerate(content.splitlines(), start=1):
            if BLOCK_START in line:
                block_start = number
            elif BLOCK_END in line:
                block_start = None
            elif block_start is None:
                for coordinate in COORDINATE.findall(line):
                    errors.append(f"{path}:{number}: {coordinate} is outside a release-please block")
            else:
                found_versions = re.findall(SEMVER, line)
                for found in found_versions:
                    if found != version:
                        errors.append(f"{path}:{number}: found {found} in a release-please block, expected {version}")
                if len(found_versions) > 1:
                    errors.append(f"{path}:{number}: Release Please rewrites only the first version on a line")
        if block_start is not None:
            errors.append(f"{path}:{block_start}: unclosed release-please block")
    return errors


def main() -> None:
    config = json.loads(CONFIG.read_text())
    manifest = json.loads(MANIFEST.read_text())
    package = config["packages"]["."]
    assert package["package-name"] == "q4j"
    assert config["include-component-in-tag"] is False
    assert manifest["."]
    sections = {entry["type"]: entry for entry in package["changelog-sections"]}
    for hidden in ("build", "ci", "test", "chore", "style"):
        assert sections[hidden]["hidden"] is True, hidden
    assert sections["deps"]["section"] == "📦 Dependencies"

    metadata = METADATA.read_text()
    artifact_ids = re.findall(r"artifactId:\s*'([^']+)'", metadata)
    assert artifact_ids and not prefixed_artifact_ids(artifact_ids)
    assert len(artifact_ids) == len(set(artifact_ids))

    matrix_names = re.findall(r"\{ name: '([^']+)'", MATRICES.read_text())
    assert matrix_names and all(not value.startswith("q4j-") for value in matrix_names)

    tracked_paths = subprocess.check_output(["git", "ls-files"], text=True).splitlines()
    tracked = "\n".join(
        (ROOT / relative).read_text(errors="replace")
        for relative in tracked_paths
        if relative not in ("tools/release_contract.py", "tools/test_release_contract.py")
    )
    assert not prefixed_coordinates(tracked)

    readmes = {
        relative: (ROOT / relative).read_text()
        for relative in tracked_paths
        if Path(relative).name == "README.md"
    }
    readme_errors = readme_version_errors(readmes, manifest["."], package.get("extra-files", []))
    if readme_errors:
        raise SystemExit("\n".join(readme_errors))
    print(f"release contract OK: {len(artifact_ids)} unique artifact IDs, {len(matrix_names)} matrix entries")


if __name__ == "__main__":
    main()
