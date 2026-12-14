#!/usr/bin/env python3
"""Validate Q4J naming, README version and Maven Central publication contracts."""
from __future__ import annotations

import re
import subprocess
from pathlib import Path

import yaml

ROOT = Path(__file__).resolve().parents[1]
DECLARATION = ROOT / ".ci/modules/release.yml"
CHANGELOG = ROOT / "CHANGELOG.md"
METADATA = ROOT / "gradle/module-metadata.gradle"
MATRICES = ROOT / ".github/workflows/reusable-module-matrices.yml"
BUILD_SCRIPT = ROOT / "build.gradle"
PUBLISH_WORKFLOW = ROOT / ".github/workflows/publish-maven-central.yml"
RELEASE_WORKFLOW = ROOT / ".github/workflows/release.yml"
PUBLISH_WORKFLOW_PATH = ".github/workflows/publish-maven-central.yml"

SEMVER = r"\d+\.\d+\.\d+(?:-[\w.]+)?(?:\+[-\w.]+)?"
COORDINATE = re.compile(rf"dev\.quokkify:[a-z0-9-]+:{SEMVER}")
CHANGELOG_SECTION = re.compile(r"^## \[?(\d+\.\d+\.\d+)\]?", re.MULTILINE)
BLOCK_START = "x-release-please-start-version"
BLOCK_END = "x-release-please-end"
# A bare "bom" coordinate says nothing about what it is a BOM of, so the BOM keeps the q4j- prefix.
BOM_ARTIFACT_ID = "q4j-bom"
PREFIXED_COORDINATE = re.compile(rf"dev\.quokkify:(?!{re.escape(BOM_ARTIFACT_ID)}(?![\w-]))q4j-")

ENVIRONMENT = "maven-central"
RELEASE_GROUP = "maven-central-${{ needs.resolve.outputs.channel == 'release' && needs.resolve.outputs.tag || 'snapshot' }}"
CHECKOUT_REF = "${{ needs.resolve.outputs.ref }}"
IDENTITY_STEP = "identity"
RELEASE_UPLOAD = "publishAndReleaseToMavenCentral"
WORKFLOW_PERMISSIONS = {"contents": "read"}
# The rendered conditions of the Release workflow's publish and back-merge jobs.
PUBLISH_CALL_IF = "needs.tag-release.outputs.released == 'true'"
BACK_MERGE_IF = (
    "always() && needs.tag-release.outputs.released == 'true' "
    "&& (needs.publish.result == 'success' || needs.publish.result == 'skipped')"
)
SNAPSHOT_UPLOAD = "publishToMavenCentral"
SECRET = re.compile(r"\$\{\{\s*secrets\.")
EXPRESSION = re.compile(r"\$\{\{")


def prefixed_artifact_ids(artifact_ids: list[str]) -> list[str]:
    """Return the artifact ids that carry the forbidden q4j- prefix."""
    return [value for value in artifact_ids if value.startswith("q4j-") and value != BOM_ARTIFACT_ID]


def prefixed_coordinates(text: str) -> list[str]:
    """Return the forbidden dev.quokkify:q4j- coordinate prefixes found in text."""
    return PREFIXED_COORDINATE.findall(text)


def glob_pattern(pattern: str) -> re.Pattern[str]:
    """Match like the release engine: `**/` is zero or more directories, `*` and `?` stay inside one segment."""
    parts = []
    index = 0
    while index < len(pattern):
        at_segment_start = index == 0 or pattern[index - 1] == "/"
        if at_segment_start and pattern.startswith("**/", index):
            parts.append("(?:[^/]+/)*")
            index += 3
        elif at_segment_start and pattern[index:] == "**":
            parts.append(".*")
            index += 2
        elif pattern[index] == "*":
            parts.append("[^/]*")
            index += 1
        elif pattern[index] == "?":
            parts.append("[^/]")
            index += 1
        else:
            parts.append(re.escape(pattern[index]))
            index += 1
    return re.compile("".join(parts))


def covered_by_version_files(path: str, version_files: list[dict]) -> bool:
    return any(
        entry.get("kind") == "annotated" and glob_pattern(entry.get("path", "")).fullmatch(path)
        for entry in version_files
    )


def readme_version_errors(readmes: dict[str, str], version: str, version_files: list[dict]) -> list[str]:
    """Return one message per README coordinate the release would not keep current."""
    errors = []
    for path, content in sorted(readmes.items()):
        has_coordinate = COORDINATE.search(content) is not None
        if not has_coordinate and BLOCK_START not in content:
            continue
        if has_coordinate and not covered_by_version_files(path, version_files):
            errors.append(f"{path}: not covered by version_files in .ci/modules/release.yml")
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
                    errors.append(f"{path}:{number}: the release rewrites only the first version on a line")
        if block_start is not None:
            errors.append(f"{path}:{block_start}: unclosed release-please block")
    return errors


def changelog_version(text: str) -> str:
    """Return the version of the top CHANGELOG section: the last release."""
    match = CHANGELOG_SECTION.search(text)
    if match is None:
        raise SystemExit("CHANGELOG.md has no release section")
    return match.group(1)


def load_workflow(path: Path) -> dict:
    return yaml.safe_load(path.read_text())


def workflow_triggers(workflow: dict) -> dict:
    # YAML 1.1 reads the bare key `on` as the boolean true.
    triggers = workflow.get("on", workflow.get(True))
    return triggers if isinstance(triggers, dict) else {}


def job_step(job: dict, step_id: str) -> dict:
    for step in job.get("steps", []):
        if step.get("id") == step_id:
            return step
    raise KeyError(step_id)


def _reads_secret(value: object) -> bool:
    return SECRET.search(yaml.safe_dump(value)) is not None


def _within_contents_read(permissions: object) -> bool:
    """True when job permissions grant at most contents: read."""
    if not isinstance(permissions, dict):
        return False
    return all(
        level == "none" or (scope == "contents" and level == "read")
        for scope, level in permissions.items()
    )


def _step_name(step: dict) -> str:
    return step.get("name") or step.get("id") or step.get("uses") or "<unnamed>"


def publish_workflow_errors(publish: dict, release: dict) -> list[str]:
    """Return one message per broken rule of the publish workflow and of its call from the Release workflow."""
    errors = []
    jobs = publish.get("jobs", {})
    for job_name, job in jobs.items():
        for step in job.get("steps", []):
            if EXPRESSION.search(step.get("run", "")):
                errors.append(f"{job_name}: step '{_step_name(step)}' interpolates an expression into run")

    if _reads_secret(publish.get("env", {})):
        errors.append("workflow: env reads a secret")
    if publish.get("permissions") != WORKFLOW_PERMISSIONS:
        errors.append("workflow: permissions must be contents: read")
    for job_name, job in jobs.items():
        if "permissions" in job and not _within_contents_read(job["permissions"]):
            errors.append(f"{job_name}: permissions grant more than contents: read")
        if job_name != "publish" and _reads_secret(job):
            errors.append(f"{job_name}: reads a secret")

    resolve = jobs.get("resolve", {})
    if sorted(resolve.get("outputs", {})) != ["channel", "ref", "tag", "version"]:
        errors.append("resolve: outputs must be channel, version, ref and tag")

    job = jobs.get("publish", {})
    if job.get("needs") != "resolve":
        errors.append("publish: must need resolve")
    if job.get("if") != "needs.resolve.outputs.channel != ''":
        errors.append("publish: must run only when resolve chose a channel")
    if job.get("environment") != ENVIRONMENT:
        errors.append(f"publish: environment must be {ENVIRONMENT}")
    concurrency = job.get("concurrency", {})
    if concurrency.get("group") != RELEASE_GROUP:
        errors.append(f"publish: concurrency group must be {RELEASE_GROUP}")
    if concurrency.get("cancel-in-progress") is not False:
        errors.append("publish: cancel-in-progress must be false")

    steps = job.get("steps", [])
    identity = next((index for index, step in enumerate(steps) if step.get("id") == IDENTITY_STEP), None)
    if identity is None:
        errors.append("publish: identity check step is missing")
        identity = len(steps)
    checkouts = [step for step in steps if "actions/checkout" in step.get("uses", "")]
    if len(checkouts) != 1:
        errors.append("publish: must check out exactly once")
    for step in checkouts:
        options = step.get("with", {})
        if options.get("ref") != CHECKOUT_REF:
            errors.append(f"publish: checkout must use ref {CHECKOUT_REF}")
        if options.get("persist-credentials") is not False:
            errors.append("publish: checkout must set persist-credentials: false")
        if options.get("fetch-depth") != 0:
            errors.append("publish: checkout must fetch tags with fetch-depth: 0")
    if _reads_secret(job.get("env", {})):
        errors.append("publish: job env reads a secret")
    for step in steps[:identity]:
        if "uses" in step and "actions/checkout" not in step["uses"]:
            errors.append(f"publish: step '{_step_name(step)}' uses an action before the identity check")
        if "gradlew" in step.get("run", ""):
            errors.append(f"publish: step '{_step_name(step)}' runs Gradle before the identity check")
        if _reads_secret(step):
            errors.append(f"publish: step '{_step_name(step)}' reads a secret before the identity check")

    after = steps[identity + 1:]
    order = []
    for step in after:
        run = step.get("run", "")
        if "validateMavenCentralPoms" in run:
            order.append("poms")
        elif "MAVEN_CENTRAL_USERNAME is not configured" in run:
            order.append("secrets")
        elif RELEASE_UPLOAD in run:
            order.append("release")
            if step.get("if") != "needs.resolve.outputs.channel == 'release'":
                errors.append(f"publish: {RELEASE_UPLOAD} must run only for a release")
        elif re.search(rf"\b{SNAPSHOT_UPLOAD}\b", run):
            order.append("snapshot")
            if step.get("if") != "needs.resolve.outputs.channel == 'snapshot'":
                errors.append(f"publish: {SNAPSHOT_UPLOAD} must run only for a snapshot")
    if order != ["poms", "secrets", "release", "snapshot"]:
        errors.append(
            "publish: after the identity check expected POM validation, secrets check, "
            f"release and snapshot uploads, found {order}"
        )

    call = release.get("jobs", {}).get("publish", {})
    if call.get("uses") != f"./{PUBLISH_WORKFLOW_PATH}" or call.get("secrets") != "inherit":
        errors.append("release.yml: job publish must call the publish workflow")
    if call.get("if") != PUBLISH_CALL_IF:
        errors.append("release.yml: job publish must run only when tag-release released")
    elif sorted(call.get("with", {})) != ["sha", "tag", "version"]:
        errors.append("release.yml: job publish must pass version, tag and sha")
    if "publish" not in (release.get("jobs", {}).get("back-merge", {}).get("needs") or []):
        errors.append("release.yml: back-merge must need publish")
    if release.get("jobs", {}).get("back-merge", {}).get("if") != BACK_MERGE_IF:
        errors.append("release.yml: back-merge must run only after publish succeeded or was skipped")
    return errors


def main() -> None:
    declaration = yaml.safe_load(DECLARATION.read_text())
    assert declaration["flow"] == "branch"
    assert declaration["publish_workflow"] == PUBLISH_WORKFLOW_PATH

    metadata = METADATA.read_text()
    artifact_ids = re.findall(r"artifactId:\s*'([^']+)'", metadata)
    assert artifact_ids and not prefixed_artifact_ids(artifact_ids)
    assert len(artifact_ids) == len(set(artifact_ids))

    matrix_names = re.findall(r"\{ name: '([^']+)'", MATRICES.read_text())
    assert matrix_names and all(not value.startswith("q4j-") for value in matrix_names)

    tracked_paths = subprocess.check_output(["git", "ls-files"], text=True, cwd=ROOT).splitlines()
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
    version = changelog_version(CHANGELOG.read_text())
    errors = readme_version_errors(readmes, version, declaration.get("version_files", []))
    errors += publish_workflow_errors(load_workflow(PUBLISH_WORKFLOW), load_workflow(RELEASE_WORKFLOW))
    if errors:
        raise SystemExit("\n".join(errors))
    print(f"release contract OK: {len(artifact_ids)} unique artifact IDs, {len(matrix_names)} matrix entries")


if __name__ == "__main__":
    main()
