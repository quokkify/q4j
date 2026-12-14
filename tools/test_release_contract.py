#!/usr/bin/env python3
"""Exercise the module README version contract and the Maven Central publication contract."""
from __future__ import annotations

import copy
import os
import stat
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))

from release_contract import (  # noqa: E402
    BUILD_SCRIPT,
    PUBLISH_WORKFLOW,
    RELEASE_WORKFLOW,
    changelog_version,
    job_step,
    load_workflow,
    prefixed_artifact_ids,
    prefixed_coordinates,
    publish_workflow_errors,
    readme_version_errors,
    workflow_triggers,
)

VERSION_FILES = [
    {"path": "common-utils/**/README.md", "kind": "annotated"},
    {"path": "data-utils/**/README.md", "kind": "annotated"},
    {"path": "integrations/**/README.md", "kind": "annotated"},
    {"path": "testng-extensions/README.md", "kind": "annotated"},
]

DEV_TIP = "a" * 40
OTHER_SHA = "b" * 40


def block(*lines: str) -> str:
    fence = "\n".join(f"    {line}" for line in lines)
    return (
        "# Module\n\n"
        "<!-- x-release-please-start-version -->\n\n"
        "```kotlin\ndependencies {\n"
        f"{fence}\n"
        "}\n```\n\n"
        "<!-- x-release-please-end -->\n"
    )


class ReadmeVersionErrorsTest(unittest.TestCase):
    def test_marked_coordinate_at_release_version_passes(self):
        readmes = {"common-utils/core/README.md": block('implementation("dev.quokkify:core:0.16.0")')}
        self.assertEqual(readme_version_errors(readmes, "0.16.0", VERSION_FILES), [])

    def test_two_coordinates_in_one_block_pass(self):
        readmes = {
            "integrations/tms/testng/README.md": block(
                'testImplementation("dev.quokkify:tms-testng:0.16.0")',
                'testImplementation("dev.quokkify:testplanit:0.16.0")',
            )
        }
        self.assertEqual(readme_version_errors(readmes, "0.16.0", VERSION_FILES), [])

    def test_exact_path_entry_covers_its_readme(self):
        readmes = {"testng-extensions/README.md": block('testImplementation("dev.quokkify:testng:0.16.0")')}
        self.assertEqual(readme_version_errors(readmes, "0.16.0", VERSION_FILES), [])

    def test_readme_without_coordinates_is_ignored(self):
        readmes = {"README.md": "# Q4J\n\nVersion 1.2.3 notes"}
        self.assertEqual(readme_version_errors(readmes, "0.16.0", VERSION_FILES), [])

    def test_unmarked_coordinate_fails(self):
        readmes = {"common-utils/core/README.md": 'implementation("dev.quokkify:core:0.16.0")\n'}
        errors = readme_version_errors(readmes, "0.16.0", VERSION_FILES)
        self.assertEqual(len(errors), 1)
        self.assertIn("common-utils/core/README.md", errors[0])
        self.assertIn("outside a release-please block", errors[0])

    def test_coordinate_at_other_version_fails(self):
        readmes = {"common-utils/core/README.md": block('implementation("dev.quokkify:core:0.15.0")')}
        errors = readme_version_errors(readmes, "0.16.0", VERSION_FILES)
        self.assertEqual(len(errors), 1)
        self.assertIn("expected 0.16.0", errors[0])

    def test_prerelease_coordinate_is_checked(self):
        readmes = {"common-utils/core/README.md": block('implementation("dev.quokkify:core:0.17.0-rc.1")')}
        errors = readme_version_errors(readmes, "0.16.0", VERSION_FILES)
        self.assertEqual(len(errors), 1)
        self.assertIn("0.17.0-rc.1", errors[0])
        self.assertIn("expected 0.16.0", errors[0])

    def test_unmarked_prerelease_coordinate_fails(self):
        readmes = {"common-utils/core/README.md": 'implementation("dev.quokkify:core:0.17.0-rc.1")\n'}
        errors = readme_version_errors(readmes, "0.16.0", VERSION_FILES)
        self.assertEqual(len(errors), 1)
        self.assertIn("outside a release-please block", errors[0])

    def test_third_party_version_inside_block_fails(self):
        readmes = {
            "common-utils/core/README.md": block(
                'implementation("dev.quokkify:core:0.16.0")',
                'implementation("org.assertj:assertj-core:3.27.3")',
            )
        }
        errors = readme_version_errors(readmes, "0.16.0", VERSION_FILES)
        self.assertEqual(len(errors), 1)
        self.assertIn("3.27.3", errors[0])

    def test_unclosed_block_fails(self):
        content = '<!-- x-release-please-start-version -->\n\nimplementation("dev.quokkify:core:0.16.0")\n'
        errors = readme_version_errors({"common-utils/core/README.md": content}, "0.16.0", VERSION_FILES)
        self.assertTrue(any("unclosed" in error for error in errors))

    def test_readme_outside_version_files_fails(self):
        readmes = {"new-area/thing/README.md": block('implementation("dev.quokkify:thing:0.16.0")')}
        errors = readme_version_errors(readmes, "0.16.0", VERSION_FILES)
        self.assertEqual(len(errors), 1)
        self.assertIn("new-area/thing/README.md", errors[0])
        self.assertIn("not covered by version_files", errors[0])

    def test_missing_version_files_entry_fails(self):
        readmes = {"data-utils/sql/README.md": block('testImplementation("dev.quokkify:sql:0.16.0")')}
        without_data_utils = [entry for entry in VERSION_FILES if not entry["path"].startswith("data-utils/")]
        errors = readme_version_errors(readmes, "0.16.0", without_data_utils)
        self.assertEqual(len(errors), 1)
        self.assertIn("not covered by version_files", errors[0])

    def test_plain_entry_does_not_cover_an_annotated_readme(self):
        readmes = {"data-utils/sql/README.md": block('testImplementation("dev.quokkify:sql:0.16.0")')}
        plain = [{"path": "data-utils/**/README.md", "kind": "plain"}]
        errors = readme_version_errors(readmes, "0.16.0", plain)
        self.assertEqual(len(errors), 1)
        self.assertIn("not covered by version_files", errors[0])

    def test_single_star_does_not_cross_directories(self):
        readmes = {"data-utils/sql/nested/README.md": block('testImplementation("dev.quokkify:sql:0.16.0")')}
        shallow = [{"path": "data-utils/*/README.md", "kind": "annotated"}]
        errors = readme_version_errors(readmes, "0.16.0", shallow)
        self.assertEqual(len(errors), 1)
        self.assertIn("not covered by version_files", errors[0])

    def test_two_versions_on_one_line_in_block_fail(self):
        line = 'implementation("dev.quokkify:core:0.16.0"); implementation("dev.quokkify:testng:0.16.0")'
        errors = readme_version_errors({"common-utils/core/README.md": block(line)}, "0.16.0", VERSION_FILES)
        self.assertEqual(len(errors), 1)
        self.assertIn("only the first version on a line", errors[0])

    def test_third_party_block_in_readme_without_coordinates_fails(self):
        readmes = {"integrations/reportportal/README.md": block('implementation("org.assertj:assertj-core:3.27.3")')}
        errors = readme_version_errors(readmes, "0.16.0", VERSION_FILES)
        self.assertEqual(len(errors), 1)
        self.assertIn("3.27.3", errors[0])

    def test_unclosed_block_in_readme_without_coordinates_fails(self):
        content = "# Module\n\n<!-- x-release-please-start-version -->\n\nSee the catalog.\n"
        errors = readme_version_errors({"integrations/reportportal/README.md": content}, "0.16.0", VERSION_FILES)
        self.assertEqual(len(errors), 1)
        self.assertIn("unclosed", errors[0])

    def test_version_outside_block_is_ignored(self):
        content = block('implementation("dev.quokkify:core:0.16.0")') + "\nKept since the 0.6.0 release.\n"
        self.assertEqual(readme_version_errors({"common-utils/core/README.md": content}, "0.16.0", VERSION_FILES), [])


class ChangelogVersionTest(unittest.TestCase):
    def test_top_section_gives_the_released_version(self):
        text = "# Changelog\n\n## [0.17.1](https://example.test/compare) (2026-12-13)\n\n## [0.17.0](x) (2026-12-06)\n"
        self.assertEqual(changelog_version(text), "0.17.1")

    def test_changelog_without_a_version_section_fails(self):
        with self.assertRaises(SystemExit):
            changelog_version("# Changelog\n")


class PrefixContractTest(unittest.TestCase):
    def test_bom_artifact_id_is_accepted(self):
        self.assertEqual(prefixed_artifact_ids(["core", "q4j-bom"]), [])

    def test_other_prefixed_artifact_id_is_rejected(self):
        self.assertEqual(prefixed_artifact_ids(["core", "q4j-core", "q4j-bom"]), ["q4j-core"])

    def test_bom_coordinate_is_accepted(self):
        self.assertEqual(prefixed_coordinates('implementation(platform("dev.quokkify:q4j-bom:<version>"))'), [])

    def test_other_prefixed_coordinate_is_rejected(self):
        self.assertEqual(len(prefixed_coordinates('implementation("dev.quokkify:q4j-core:0.16.0")')), 1)

    def test_bom_lookalike_coordinate_is_rejected(self):
        self.assertEqual(len(prefixed_coordinates("dev.quokkify:q4j-bomb:1.0.0")), 1)


class PublishTriggersTest(unittest.TestCase):
    def setUp(self):
        self.triggers = workflow_triggers(load_workflow(PUBLISH_WORKFLOW))

    def test_release_workflow_calls_it_with_version_tag_and_sha(self):
        inputs = self.triggers["workflow_call"]["inputs"]
        self.assertEqual(sorted(inputs), ["sha", "tag", "version"])
        for name, spec in inputs.items():
            self.assertEqual(spec["type"], "string", name)
            self.assertIs(spec["required"], True, name)

    def test_snapshot_follows_build_modules_on_dev(self):
        run = self.triggers["workflow_run"]
        self.assertEqual(run["workflows"], ["Build modules"])
        self.assertEqual(run["branches"], ["dev"])
        self.assertEqual(run["types"], ["completed"])

    def test_manual_run_takes_an_existing_tag(self):
        inputs = self.triggers["workflow_dispatch"]["inputs"]
        self.assertEqual(list(inputs), ["tag"])
        self.assertIs(inputs["tag"]["required"], True)
        self.assertEqual(inputs["tag"]["type"], "string")

    def test_no_other_trigger(self):
        self.assertEqual(sorted(self.triggers), ["workflow_call", "workflow_dispatch", "workflow_run"])


class PublishWorkflowContractTest(unittest.TestCase):
    def setUp(self):
        self.publish = load_workflow(PUBLISH_WORKFLOW)
        self.release = load_workflow(RELEASE_WORKFLOW)

    def test_workflows_meet_the_contract(self):
        self.assertEqual(publish_workflow_errors(self.publish, self.release), [])

    def test_no_release_please_file_is_read(self):
        self.assertNotIn(".github/release-please", PUBLISH_WORKFLOW.read_text())
        self.assertNotIn("release-please", BUILD_SCRIPT.read_text())

    def test_build_defaults_to_dev_snapshot(self):
        self.assertIn("providers.gradleProperty('version').getOrElse('dev-SNAPSHOT')", BUILD_SCRIPT.read_text())

    def test_publish_job_without_environment_is_rejected(self):
        broken = copy.deepcopy(self.publish)
        del broken["jobs"]["publish"]["environment"]
        self.assertIn("publish: environment must be maven-central", publish_workflow_errors(broken, self.release))

    def test_cancelling_concurrency_is_rejected(self):
        broken = copy.deepcopy(self.publish)
        broken["jobs"]["publish"]["concurrency"]["cancel-in-progress"] = True
        self.assertIn("publish: cancel-in-progress must be false", publish_workflow_errors(broken, self.release))

    def test_shared_concurrency_group_is_rejected(self):
        broken = copy.deepcopy(self.publish)
        broken["jobs"]["publish"]["concurrency"]["group"] = "maven-central"
        errors = publish_workflow_errors(broken, self.release)
        self.assertTrue(any(error.startswith("publish: concurrency group") for error in errors), errors)

    def test_gradle_before_identity_check_is_rejected(self):
        broken = copy.deepcopy(self.publish)
        steps = broken["jobs"]["publish"]["steps"]
        identity = next(index for index, step in enumerate(steps) if step.get("id") == "identity")
        steps.insert(identity, {"name": "Early build", "run": "./gradlew build"})
        errors = publish_workflow_errors(broken, self.release)
        self.assertIn("publish: step 'Early build' runs Gradle before the identity check", errors)

    def test_secret_before_identity_check_is_rejected(self):
        broken = copy.deepcopy(self.publish)
        steps = broken["jobs"]["publish"]["steps"]
        identity = next(index for index, step in enumerate(steps) if step.get("id") == "identity")
        steps.insert(identity, {"name": "Leak", "env": {"KEY": "${{ secrets.SIGNING_IN_MEMORY_KEY }}"}, "run": "true"})
        errors = publish_workflow_errors(broken, self.release)
        self.assertIn("publish: step 'Leak' reads a secret before the identity check", errors)

    def test_secret_in_resolve_job_is_rejected(self):
        broken = copy.deepcopy(self.publish)
        broken["jobs"]["resolve"]["steps"][0]["env"]["KEY"] = "${{ secrets.MAVEN_CENTRAL_PASSWORD }}"
        self.assertIn("resolve: reads a secret", publish_workflow_errors(broken, self.release))

    def test_interpolation_into_run_is_rejected(self):
        broken = copy.deepcopy(self.publish)
        step = job_step(broken["jobs"]["publish"], "identity")
        step["run"] = 'echo "${{ needs.resolve.outputs.version }}"'
        errors = publish_workflow_errors(broken, self.release)
        self.assertTrue(any("interpolates an expression into run" in error for error in errors), errors)

    def test_persisted_checkout_credentials_are_rejected(self):
        broken = copy.deepcopy(self.publish)
        checkout = next(step for step in broken["jobs"]["publish"]["steps"] if "actions/checkout" in step.get("uses", ""))
        checkout["with"]["persist-credentials"] = True
        self.assertIn("publish: checkout must set persist-credentials: false", publish_workflow_errors(broken, self.release))

    def test_release_without_publish_call_is_rejected(self):
        broken = copy.deepcopy(self.release)
        del broken["jobs"]["publish"]
        self.assertIn("release.yml: job publish must call the publish workflow", publish_workflow_errors(self.publish, broken))

    def test_back_merge_not_waiting_for_publication_is_rejected(self):
        broken = copy.deepcopy(self.release)
        broken["jobs"]["back-merge"]["needs"] = ["tag-release"]
        self.assertIn("release.yml: back-merge must need publish", publish_workflow_errors(self.publish, broken))

    def test_back_merge_after_a_failed_publication_is_rejected(self):
        for condition in ("always()", "always() && needs.tag-release.outputs.released == 'true'"):
            with self.subTest(condition=condition):
                broken = copy.deepcopy(self.release)
                broken["jobs"]["back-merge"]["if"] = condition
                errors = publish_workflow_errors(self.publish, broken)
                self.assertIn("release.yml: back-merge must run only after publish succeeded or was skipped", errors)

    def test_publish_call_without_released_condition_is_rejected(self):
        broken = copy.deepcopy(self.release)
        del broken["jobs"]["publish"]["if"]
        errors = publish_workflow_errors(self.publish, broken)
        self.assertIn("release.yml: job publish must run only when tag-release released", errors)

    def test_secret_in_workflow_env_is_rejected(self):
        broken = copy.deepcopy(self.publish)
        broken["env"] = {"KEY": "${{ secrets.SIGNING_IN_MEMORY_KEY }}"}
        self.assertIn("workflow: env reads a secret", publish_workflow_errors(broken, self.release))

    def test_secret_in_publish_job_env_is_rejected(self):
        broken = copy.deepcopy(self.publish)
        broken["jobs"]["publish"]["env"] = {"KEY": "${{ secrets.SIGNING_IN_MEMORY_KEY }}"}
        self.assertIn("publish: job env reads a secret", publish_workflow_errors(broken, self.release))

    def test_secret_in_another_job_is_rejected(self):
        broken = copy.deepcopy(self.publish)
        broken["jobs"]["extra"] = {
            "runs-on": "ubuntu-latest",
            "steps": [{"run": "true", "env": {"KEY": "${{ secrets.MAVEN_CENTRAL_PASSWORD }}"}}],
        }
        self.assertIn("extra: reads a secret", publish_workflow_errors(broken, self.release))

    def test_broader_workflow_permissions_are_rejected(self):
        for permissions in ("write-all", "read-all", {"contents": "write"}, {"contents": "read", "id-token": "write"}):
            with self.subTest(permissions=permissions):
                broken = copy.deepcopy(self.publish)
                broken["permissions"] = permissions
                errors = publish_workflow_errors(broken, self.release)
                self.assertIn("workflow: permissions must be contents: read", errors)

    def test_broader_job_permissions_are_rejected(self):
        for job in ("resolve", "publish"):
            for permissions in ("write-all", {"contents": "write"}, {"packages": "read"}):
                with self.subTest(job=job, permissions=permissions):
                    broken = copy.deepcopy(self.publish)
                    broken["jobs"][job]["permissions"] = permissions
                    errors = publish_workflow_errors(broken, self.release)
                    self.assertIn(f"{job}: permissions grant more than contents: read", errors)

    def test_narrower_job_permissions_are_accepted(self):
        broken = copy.deepcopy(self.publish)
        broken["jobs"]["resolve"]["permissions"] = {"contents": "read"}
        broken["jobs"]["publish"]["permissions"] = {"contents": "none"}
        self.assertEqual(publish_workflow_errors(broken, self.release), [])

    def test_action_before_identity_check_is_rejected(self):
        broken = copy.deepcopy(self.publish)
        steps = broken["jobs"]["publish"]["steps"]
        identity = next(index for index, step in enumerate(steps) if step.get("id") == "identity")
        steps.insert(identity, {"name": "Early Gradle", "uses": "gradle/actions/setup-gradle@v5"})
        errors = publish_workflow_errors(broken, self.release)
        self.assertIn("publish: step 'Early Gradle' uses an action before the identity check", errors)


def run_script(script: str, env: dict[str, str], cwd: Path, path_prefix: Path | None = None) -> tuple[int, dict[str, str], str]:
    """Run a workflow `run:` script with bash the way Actions does; return exit code, outputs and stderr."""
    with tempfile.NamedTemporaryFile("r", suffix=".out", delete=False) as output:
        output_path = Path(output.name)
    try:
        full_env = {
            "PATH": (f"{path_prefix}{os.pathsep}" if path_prefix else "") + os.environ["PATH"],
            "HOME": os.environ.get("HOME", "/tmp"),
            "GITHUB_OUTPUT": str(output_path),
            "GITHUB_REPOSITORY": "quokkify/q4j",
            **env,
        }
        result = subprocess.run(
            ["bash", "--noprofile", "--norc", "-e", "-o", "pipefail", "-c", script],
            cwd=cwd,
            env=full_env,
            capture_output=True,
            text=True,
            check=False,
        )
        outputs = {}
        for line in output_path.read_text().splitlines():
            key, _, value = line.partition("=")
            outputs[key] = value
        return result.returncode, outputs, result.stdout + result.stderr
    finally:
        output_path.unlink(missing_ok=True)


class ResolveBehaviourTest(unittest.TestCase):
    """Runs the resolve step as written in the workflow, with `gh` replaced by a stub that reports the tip of dev."""

    def setUp(self):
        workflow = load_workflow(PUBLISH_WORKFLOW)
        step = job_step(workflow["jobs"]["resolve"], "resolve")
        self.script = step["run"]
        self.env_names = sorted(step["env"])
        self.tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self.tmp.cleanup)
        bin_dir = Path(self.tmp.name) / "bin"
        bin_dir.mkdir()
        stub = bin_dir / "gh"
        stub.write_text('#!/usr/bin/env bash\nprintf "%s\\n" "$FAKE_DEV_TIP"\n')
        stub.chmod(stub.stat().st_mode | stat.S_IEXEC)
        self.bin_dir = bin_dir

    def resolve(self, **values: str) -> tuple[int, dict[str, str], str]:
        env = {name: "" for name in self.env_names}
        env.update(values)
        env.setdefault("FAKE_DEV_TIP", DEV_TIP)
        return run_script(self.script, env, Path(self.tmp.name), self.bin_dir)

    def snapshot_event(self, **overrides: str) -> dict[str, str]:
        values = {
            "EVENT_NAME": "workflow_run",
            "RUN_CONCLUSION": "success",
            "RUN_EVENT": "push",
            "RUN_BRANCH": "dev",
            "RUN_REPOSITORY": "quokkify/q4j",
            "RUN_SHA": DEV_TIP,
        }
        values.update(overrides)
        return values

    def test_step_reads_only_the_declared_inputs(self):
        self.assertEqual(
            self.env_names,
            sorted([
                "EVENT_NAME", "GH_TOKEN", "INPUT_SHA", "INPUT_TAG", "INPUT_VERSION",
                "RUN_BRANCH", "RUN_CONCLUSION", "RUN_EVENT", "RUN_REPOSITORY", "RUN_SHA",
            ]),
        )

    def test_release_call_publishes_the_given_commit(self):
        code, outputs, log = self.resolve(EVENT_NAME="push", INPUT_VERSION="0.18.0", INPUT_TAG="v0.18.0", INPUT_SHA=OTHER_SHA)
        self.assertEqual(code, 0, log)
        self.assertEqual(outputs, {"channel": "release", "version": "0.18.0", "tag": "v0.18.0", "ref": OTHER_SHA})

    def test_release_call_with_mismatched_tag_fails(self):
        code, _, log = self.resolve(EVENT_NAME="push", INPUT_VERSION="0.18.0", INPUT_TAG="v0.18.1", INPUT_SHA=OTHER_SHA)
        self.assertNotEqual(code, 0, log)

    def test_release_call_with_prerelease_version_fails(self):
        code, _, log = self.resolve(EVENT_NAME="push", INPUT_VERSION="0.18.0-rc.1", INPUT_TAG="v0.18.0-rc.1", INPUT_SHA=OTHER_SHA)
        self.assertNotEqual(code, 0, log)

    def test_release_call_with_malformed_sha_fails(self):
        code, _, log = self.resolve(EVENT_NAME="push", INPUT_VERSION="0.18.0", INPUT_TAG="v0.18.0", INPUT_SHA="main")
        self.assertNotEqual(code, 0, log)

    def test_manual_run_publishes_the_tag(self):
        code, outputs, log = self.resolve(EVENT_NAME="workflow_dispatch", INPUT_TAG="v0.2.0")
        self.assertEqual(code, 0, log)
        self.assertEqual(outputs, {"channel": "release", "version": "0.2.0", "tag": "v0.2.0", "ref": "refs/tags/v0.2.0"})

    def test_manual_run_with_malformed_prerelease_or_missing_tag_fails(self):
        for tag in ("0.2.0", "v0.2", "v0.2.0-rc.1", "v01.2.0", "v0.2.0\nv0.3.0", ""):
            with self.subTest(tag=tag):
                code, outputs, log = self.resolve(EVENT_NAME="workflow_dispatch", INPUT_TAG=tag)
                self.assertNotEqual(code, 0, log)
                self.assertNotIn("channel", outputs)

    def test_green_push_build_at_the_tip_of_dev_publishes_a_snapshot(self):
        code, outputs, log = self.resolve(**self.snapshot_event())
        self.assertEqual(code, 0, log)
        self.assertEqual(outputs, {"channel": "snapshot", "version": "dev-SNAPSHOT", "tag": "", "ref": DEV_TIP})

    def test_any_failed_snapshot_condition_publishes_nothing(self):
        cases = {
            "failed build": {"RUN_CONCLUSION": "failure"},
            "cancelled build": {"RUN_CONCLUSION": "cancelled"},
            "not a push": {"RUN_EVENT": "pull_request"},
            "other branch": {"RUN_BRANCH": "main"},
            "other repository": {"RUN_REPOSITORY": "someone/q4j"},
            "older commit": {"RUN_SHA": OTHER_SHA},
        }
        for label, override in cases.items():
            with self.subTest(label):
                code, outputs, log = self.resolve(**self.snapshot_event(**override))
                self.assertEqual(code, 0, log)
                self.assertEqual(outputs.get("channel"), "", log)
                self.assertIn("::notice::", log)


class IdentityBehaviourTest(unittest.TestCase):
    """Runs the identity step as written in the workflow inside a throwaway Git repository."""

    def setUp(self):
        workflow = load_workflow(PUBLISH_WORKFLOW)
        step = job_step(workflow["jobs"]["publish"], "identity")
        self.script = step["run"]
        self.assertEqual(sorted(step["env"]), ["CHANNEL", "REF", "TAG", "VERSION"])
        self.tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self.tmp.cleanup)
        self.repo = Path(self.tmp.name)
        git = {"cwd": self.repo, "check": True, "capture_output": True}
        subprocess.run(["git", "init", "-q"], **git)
        identity = [
            "-c", "user.name=t", "-c", "user.email=t@example.invalid",
            "-c", "commit.gpgsign=false", "-c", "tag.gpgsign=false",
        ]
        subprocess.run(["git", *identity, "commit", "-q", "--allow-empty", "-m", "first"], **git)
        self.tagged = subprocess.run(["git", "rev-parse", "HEAD"], **git, text=True).stdout.strip()
        subprocess.run(["git", *identity, "tag", "-a", "-m", "v0.18.0", "v0.18.0"], **git)
        subprocess.run(["git", *identity, "commit", "-q", "--allow-empty", "-m", "second"], **git)
        self.head = subprocess.run(["git", "rev-parse", "HEAD"], **git, text=True).stdout.strip()
        # The checkout with fetch-depth: 0 fetches every branch to refs/remotes/origin/*; main holds both commits.
        subprocess.run(["git", "update-ref", "refs/remotes/origin/main", self.head], **git)
        # A tagged commit that never reached main.
        subprocess.run(["git", *identity, "checkout", "-q", "-b", "side", self.tagged], **git)
        subprocess.run(["git", *identity, "commit", "-q", "--allow-empty", "-m", "side"], **git)
        self.side = subprocess.run(["git", "rev-parse", "HEAD"], **git, text=True).stdout.strip()
        subprocess.run(["git", *identity, "tag", "-a", "-m", "v0.99.0", "v0.99.0"], **git)
        subprocess.run(["git", "checkout", "-q", self.head], **git)
        self.git = git

    def check(self, **env: str) -> tuple[int, str]:
        code, _, log = run_script(self.script, env, self.repo)
        return code, log

    def checkout_tagged(self):
        subprocess.run(["git", "checkout", "-q", self.tagged], **self.git)

    def test_tagged_commit_passes(self):
        self.checkout_tagged()
        code, log = self.check(CHANNEL="release", VERSION="0.18.0", TAG="v0.18.0", REF=self.tagged)
        self.assertEqual(code, 0, log)

    def test_manual_run_on_the_tag_passes(self):
        self.checkout_tagged()
        code, log = self.check(CHANNEL="release", VERSION="0.18.0", TAG="v0.18.0", REF="refs/tags/v0.18.0")
        self.assertEqual(code, 0, log)

    def test_tag_on_another_commit_fails(self):
        code, log = self.check(CHANNEL="release", VERSION="0.18.0", TAG="v0.18.0", REF=self.head)
        self.assertNotEqual(code, 0, log)

    def test_checkout_other_than_the_given_commit_fails(self):
        self.checkout_tagged()
        code, log = self.check(CHANNEL="release", VERSION="0.18.0", TAG="v0.18.0", REF=self.head)
        self.assertNotEqual(code, 0, log)

    def test_missing_tag_fails(self):
        self.checkout_tagged()
        code, log = self.check(CHANNEL="release", VERSION="0.19.0", TAG="v0.19.0", REF=self.tagged)
        self.assertNotEqual(code, 0, log)

    def test_tag_not_matching_version_fails(self):
        self.checkout_tagged()
        code, log = self.check(CHANNEL="release", VERSION="0.18.1", TAG="v0.18.0", REF=self.tagged)
        self.assertNotEqual(code, 0, log)

    def test_prerelease_version_fails(self):
        self.checkout_tagged()
        code, log = self.check(CHANNEL="release", VERSION="0.18.0-rc.1", TAG="v0.18.0-rc.1", REF=self.tagged)
        self.assertNotEqual(code, 0, log)

    def test_snapshot_at_the_built_commit_passes(self):
        code, log = self.check(CHANNEL="snapshot", VERSION="dev-SNAPSHOT", TAG="", REF=self.head)
        self.assertEqual(code, 0, log)

    def test_snapshot_with_another_version_fails(self):
        code, log = self.check(CHANNEL="snapshot", VERSION="0.18.0", TAG="", REF=self.head)
        self.assertNotEqual(code, 0, log)

    def test_snapshot_at_another_commit_fails(self):
        code, log = self.check(CHANNEL="snapshot", VERSION="dev-SNAPSHOT", TAG="", REF=self.tagged)
        self.assertNotEqual(code, 0, log)

    def test_tag_on_the_tip_of_main_passes(self):
        subprocess.run(["git", "tag", "v0.18.1"], **self.git)
        code, log = self.check(CHANNEL="release", VERSION="0.18.1", TAG="v0.18.1", REF="refs/tags/v0.18.1")
        self.assertEqual(code, 0, log)

    def test_tag_on_a_commit_not_on_main_fails(self):
        subprocess.run(["git", "checkout", "-q", self.side], **self.git)
        code, log = self.check(CHANNEL="release", VERSION="0.99.0", TAG="v0.99.0", REF="refs/tags/v0.99.0")
        self.assertNotEqual(code, 0, log)
        self.assertIn("not on main", log)

    def test_release_without_main_in_the_clone_fails(self):
        subprocess.run(["git", "update-ref", "-d", "refs/remotes/origin/main"], **self.git)
        self.checkout_tagged()
        code, log = self.check(CHANNEL="release", VERSION="0.18.0", TAG="v0.18.0", REF=self.tagged)
        self.assertNotEqual(code, 0, log)

    def test_snapshot_does_not_require_main(self):
        subprocess.run(["git", "checkout", "-q", self.side], **self.git)
        code, log = self.check(CHANNEL="snapshot", VERSION="dev-SNAPSHOT", TAG="", REF=self.side)
        self.assertEqual(code, 0, log)

    def test_unknown_channel_fails(self):
        code, log = self.check(CHANNEL="", VERSION="dev-SNAPSHOT", TAG="", REF=self.head)
        self.assertNotEqual(code, 0, log)


if __name__ == "__main__":
    unittest.main()
