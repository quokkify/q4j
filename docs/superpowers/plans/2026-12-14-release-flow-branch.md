# Branch release flow for Q4J Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Q4J releases through `dev → release/X.Y.Z → main`, publishes each release to Maven Central from the release run, and publishes `dev-SNAPSHOT` after every green build of `dev`.

**Architecture:** The release module of `quokkify/ci-kit` is re-rendered with `release_flow: branch`; its `Release` workflow calls the project-owned `publish-maven-central.yml` after the tag exists and opens the back-merge only when publication succeeded. The same publish workflow follows `Build modules` on `dev` for snapshots and keeps a manual republish of an existing tag.

**Tech Stack:** GitHub Actions, Copier (ci-kit template `v4.6.0`), Gradle with `com.vanniktech.maven.publish`, Python for the contract checks in `tools/`.

**Spec:** `docs/superpowers/specs/2026-12-07-dev-main-release-flow-design.md` in `quokkify/ci-kit`, section 5.3 "Publish contract for consumers". The consumer reference is the "Releasing" chapter of `docs/ci-kit.md` in this repository.

## Global Constraints

- The repository settings, rulesets and the default branch (`dev`) are already migrated. This plan changes files only.
- Rendered files (`.github/workflows/release.yml`, `.ci/modules/release.yml`, `.copier-answers.release.yml`) come from Copier, never from hand edits.
- Release answers, exactly:
  - `release_flow: branch`
  - `release_bump_minor_pre_major: true`
  - `release_types: [feat, fix, deps, docs, perf, refactor]` (the visible changelog sections of the Release Please configuration, in its order)
  - `release_version_files`: `common-utils/**/README.md`, `data-utils/**/README.md`, `integrations/**/README.md`, `testng-extensions/README.md`, each `kind: annotated`
  - `release_publish_workflow: .github/workflows/publish-maven-central.yml`
  - `release_publish_permissions: {contents: read}`
- The README version blocks keep their `x-release-please-start-version` / `x-release-please-end` markers: the release engine reads the same markers.
- Snapshot identity is constant: Maven version `dev-SNAPSHOT`. Snapshots never create tags or GitHub Releases.
- Release publication keeps today's guarantees: stable `vX.Y.Z` tag only, the checked-out commit is the tagged commit, POM validation and the secrets check run before the upload, one upload per tag at a time.
- Secrets stay in the `maven-central` environment and are read only by the publish job. No secret reaches a step that runs before the identity checks.

## Review Focus

- A `workflow_run` of `Build modules` that is not a green push build of this repository's `dev` (a failed run, another branch, another repository, an older commit that is no longer the tip of `dev`) must publish nothing.
- A release call whose tag does not point at the given commit must fail before any Gradle task runs.
- A manual run with a malformed, prerelease or missing tag must fail before any Gradle task runs.
- A build without `-Pversion` must produce `dev-SNAPSHOT`, with no file read from `.github/release-please/`.
- A release and a snapshot running at the same time must not cancel each other.

---

### Task 1: Render the branch flow

**Files:**

- Modify (by Copier): `.copier-answers.release.yml`, `.ci/modules/release.yml`, `.github/workflows/release.yml`
- Delete (by Copier): `.github/release-please/`

- [ ] **Step 1:** On a clean tree run `copier update --trust -a .copier-answers.release.yml --vcs-ref v4.6.0 --defaults --data-file <answers.yml>` with the answers of Global Constraints.
- [ ] **Step 2:** Check the result: `release.yml` has the jobs `create-release-branch`, `refresh-release-branch`, `release-guard`, `tag-release`, `publish` (calls `./.github/workflows/publish-maven-central.yml` with `version`, `tag`, `sha`, `secrets: inherit`) and `back-merge` (needs `tag-release` and `publish`); `.github/release-please/` is gone; `ci-kit plan --repo .` prints no `CIK-` error.

### Task 2: Default version `dev-SNAPSHOT`

**Files:**

- Modify: `build.gradle` (the `releaseManifest` / `q4jVersion` lines)

- [ ] **Step 1:** Replace the manifest read with `providers.gradleProperty('version').getOrElse('dev-SNAPSHOT')`.
- [ ] **Step 2:** `./gradlew properties -q --console=plain | grep '^version:'` prints `version: dev-SNAPSHOT`; with `-Pversion=1.2.3` it prints `version: 1.2.3`.
- [ ] **Step 3:** Find everything else that assumed `<manifest version>-SNAPSHOT` (build logic, tests, scripts, docs) and move it to the new default.

### Task 3: Publish workflow on the contract

**Files:**

- Modify: `.github/workflows/publish-maven-central.yml`
- Modify: `tools/release_contract.py`, `tools/test_release_contract.py` (they assert the release and publication contract)

**Interfaces:**

```yaml
on:
  workflow_call:
    inputs:
      version: { type: string, required: true }
      tag: { type: string, required: true }
      sha: { type: string, required: true }
  workflow_run:
    workflows: ["Build modules"]
    branches: [dev]
    types: [completed]
  workflow_dispatch:
    inputs:
      tag:
        description: Existing release tag to publish again, for example v0.2.0
        type: string
        required: true
```

Job `resolve` outputs `channel` (`release`, `snapshot` or empty for "publish nothing"), `version`, `ref` and `tag`:

| Trigger                 | Detected by                                             | channel              | version             | ref                     |
| ----------------------- | ------------------------------------------------------- | -------------------- | ------------------- | ----------------------- |
| called by `release.yml` | `inputs.version != ''` (the event name is the caller's) | `release`            | `inputs.version`    | `inputs.sha`            |
| manual                  | `github.event_name == 'workflow_dispatch'`              | `release`            | the tag without `v` | the tag                 |
| after `Build modules`   | `github.event_name == 'workflow_run'`                   | `snapshot`, or empty | `dev-SNAPSHOT`      | `workflow_run.head_sha` |

Snapshot conditions, all required, else the run ends green with a notice and publishes nothing: `workflow_run.conclusion == 'success'`, `workflow_run.event == 'push'`, `workflow_run.head_branch == 'dev'`, `workflow_run.head_repository.full_name == github.repository`, and `head_sha` is still the tip of `dev`.

Job `publish` (`environment: maven-central`, runs only when `channel` is not empty):

- concurrency group `maven-central-<tag>` for a release and `maven-central-snapshot` for a snapshot, `cancel-in-progress: false` for both;
- checks out `ref`;
- release: asserts the version is `X.Y.Z`, that the tag is `v<version>` and that it points at the checked-out commit; then `validateMavenCentralPoms`, the secrets check and `publishAndReleaseToMavenCentral -Pversion=<version>`;
- snapshot: `validateMavenCentralPoms`, the secrets check and the plugin's snapshot upload with `-Pversion=dev-SNAPSHOT`. Take the task name and the snapshot repository from the documentation of `com.vanniktech.maven.publish` for the version in `build.gradle`; do not guess.

- [ ] **Step 1:** Write the failing contract tests first: `tools/test_release_contract.py` covers the three triggers, the five snapshot conditions, the release identity checks, the two concurrency groups, the absence of any `.github/release-please/` reference, and that `release.yml` calls this workflow.
- [ ] **Step 2:** Run them; they fail against the current workflow.
- [ ] **Step 3:** Rewrite the workflow and `tools/release_contract.py`.
- [ ] **Step 4:** `python tools/release_contract.py`, the unit tests and `actionlint .github/workflows/publish-maven-central.yml` pass.

### Task 4: Documentation

**Files:**

- Modify: `docs/publishing.md`; any contributor document that says pull requests go into `main` or that Release Please cuts the release

- [ ] **Step 1:** `docs/publishing.md`: the release section describes the new chain (run `Release` on `dev`, merge `Release X.Y.Z` into `main` with a merge commit, the tag, publication, the back-merge that waits for publication); recovery is "re-run the failed job" or the manual run with the tag; add a "Snapshots" section (when one is published, the coordinates `dev.quokkify:<module>:dev-SNAPSHOT`, the repository URL consumers add, and that the namespace must have snapshots enabled in the Central Portal); the local-validation section states the `dev-SNAPSHOT` default.
- [ ] **Step 2:** Sweep `README.md`, `CONTRIBUTING.md`, `AGENTS.md` and `docs/` (not `docs/ci-kit.md`, not `docs/superpowers/`) for statements that are no longer true and fix them minimally.

### Task 5: Verify and commit

- [ ] **Step 1:** `python tools/release_contract.py`; `python -m unittest discover -s tools -p 'test_release_contract.py'`; `python tools/ci/project_contract.py`; `ci-kit plan --repo .`; `./gradlew validateMavenCentralPoms -Pversion=dev-SNAPSHOT --console=plain`; Prettier on the changed Markdown and YAML as `Run prettier` does; `git diff --check`.
- [ ] **Step 2:** One commit: `chore(release): release through the dev to main branch flow`.

## After the merge (operator)

1. `Build modules` on `dev` goes green and the snapshot run publishes `dev-SNAPSHOT`; `dev.quokkify:core:dev-SNAPSHOT` resolves from the snapshot repository.
2. Migration dry run exits 0; `ci-kit release doctor` is green; a dry-run cut shows the next version.
3. `Release` on `dev`, merge `Release X.Y.Z` with a merge commit, then check the tag, the GitHub Release, the artifacts on Maven Central and the back-merge that merges by itself.
