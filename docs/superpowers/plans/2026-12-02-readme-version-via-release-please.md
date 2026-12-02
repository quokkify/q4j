# Module README Versions via release-please Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Module README coordinates (`dev.quokkify:<module>:<version>`) are rewritten by the release PR itself, and Renovate no longer looks Q4J modules up on Maven Central.

**Architecture:** release-please's generic updater rewrites versions between HTML-comment block markers in every module README, selected by `extra-files` globs. The Renovate regex manager that did this job is removed. A pure function in `tools/release_contract.py` fails CI when a README coordinate is unmarked, uncovered, or off-version.

**Tech Stack:** release-please (via `quokkify/project-toolkit` reusable workflow, `release-please-action` v5.0.0), Renovate config, Python 3 standard library (`unittest`), Prettier.

**Spec:** `docs/superpowers/specs/2026-12-02-readme-version-via-release-please-design.md`

## Global Constraints

- Work on a new branch cut from current `origin/main`, in a worktree under `~/Code/quokkify/.worktrees/q4j/<branch-slug>`. The checkout where this plan was written is far behind `main`; move the spec and this plan into the worktree, do not build on the stale branch.
- State on `origin/main` when the plan was written: manifest version `0.16.0`; 37 module READMEs holding 39 coordinates, all at `0.16.0`; two READMEs (`integrations/testplanit/README.md`, `integrations/tms/testng/README.md`) hold two coordinates in one code fence. Re-count before editing.
- `extra-files` entries, exactly:
  - `{ "type": "generic", "path": "common-utils/**/README.md", "glob": true }`
  - `{ "type": "generic", "path": "data-utils/**/README.md", "glob": true }`
  - `{ "type": "generic", "path": "integrations/**/README.md", "glob": true }`
  - `{ "type": "generic", "path": "testng-extensions/README.md" }`
- Marker lines, exactly: `<!-- x-release-please-start-version -->` and `<!-- x-release-please-end -->`, each on its own line outside the code fence, separated from the fence by one blank line.
- A marker block contains only Q4J coordinates, one per line: the generic updater rewrites the first semver-looking value on every line inside it.
- `docs/publishing.md` and `CHANGELOG.md` are out of scope; their coordinates are historical examples.
- The repository is public: no employer information, internal URLs, tokens, or machine paths in any committed file.
- `prettier --check .` runs on `main`; format every changed `.md` and `.json` before committing.
- Commit, push, and open a PR only when the user asks.

## Review Focus

1. A README with a coordinate is added in a directory no `extra-files` entry covers: CI must fail and name the file.
2. A third-party version sits inside a marker block: CI must fail, because the next release would rewrite it.
3. A start marker has no end marker: CI must fail, because the updater would treat the rest of the file as a block.
4. An `extra-files` entry is dropped from the config while markers remain: CI must fail.
5. A coordinate carries a pre-release version (`0.17.0-rc.1`): it is still recognised as a coordinate and still checked.

Each line is pinned by a test in Task 1.

---

### Task 1: README version guard

**Files:**

- Modify: `tools/release_contract.py`
- Create: `tools/test_release_contract.py`

**Interfaces:**

- Produces: `readme_version_errors(readmes: dict[str, str], version: str, extra_files: list) -> list[str]` in `tools/release_contract.py`. `readmes` maps a repository-relative POSIX path to file content, `version` is the manifest version, `extra_files` is the `extra-files` value of the `.` package (an empty list when absent). Returns one message per violation; an empty list means the contract holds. Not called from `main()` in this task.

- [ ] **Step 1: Write the failing tests**

`tools/test_release_contract.py`, `unittest`, importing `readme_version_errors` from `release_contract`. Shared fixtures: `EXTRA` is the four entries from Global Constraints; `block(*lines)` builds a README string with the given fence lines between the two markers.

```python
def test_marked_coordinate_at_manifest_version_passes(self):
    readmes = {"common-utils/core/README.md": block('implementation("dev.quokkify:core:0.16.0")')}
    self.assertEqual(readme_version_errors(readmes, "0.16.0", EXTRA), [])

def test_two_coordinates_in_one_block_pass(self):
    readmes = {"integrations/tms/testng/README.md": block(
        'testImplementation("dev.quokkify:tms-testng:0.16.0")',
        'testImplementation("dev.quokkify:testplanit:0.16.0")')}
    self.assertEqual(readme_version_errors(readmes, "0.16.0", EXTRA), [])

def test_readme_without_coordinates_is_ignored(self):
    self.assertEqual(readme_version_errors({"README.md": "# Q4J\n\nVersion 1.2.3 notes"}, "0.16.0", EXTRA), [])

def test_unmarked_coordinate_fails(self):
    readmes = {"common-utils/core/README.md": 'implementation("dev.quokkify:core:0.16.0")\n'}
    errors = readme_version_errors(readmes, "0.16.0", EXTRA)
    self.assertEqual(len(errors), 1)
    self.assertIn("common-utils/core/README.md", errors[0])
    self.assertIn("outside a release-please block", errors[0])

def test_coordinate_at_other_version_fails(self):
    readmes = {"common-utils/core/README.md": block('implementation("dev.quokkify:core:0.15.0")')}
    errors = readme_version_errors(readmes, "0.16.0", EXTRA)
    self.assertEqual(len(errors), 1)
    self.assertIn("expected 0.16.0", errors[0])

def test_prerelease_coordinate_is_checked(self):
    readmes = {"common-utils/core/README.md": block('implementation("dev.quokkify:core:0.17.0-rc.1")')}
    self.assertIn("expected 0.16.0", readme_version_errors(readmes, "0.16.0", EXTRA)[0])

def test_third_party_version_inside_block_fails(self):
    readmes = {"common-utils/core/README.md": block(
        'implementation("dev.quokkify:core:0.16.0")',
        'implementation("org.assertj:assertj-core:3.27.3")')}
    errors = readme_version_errors(readmes, "0.16.0", EXTRA)
    self.assertEqual(len(errors), 1)
    self.assertIn("3.27.3", errors[0])

def test_unclosed_block_fails(self):
    content = '<!-- x-release-please-start-version -->\n\nimplementation("dev.quokkify:core:0.16.0")\n'
    errors = readme_version_errors({"common-utils/core/README.md": content}, "0.16.0", EXTRA)
    self.assertTrue(any("unclosed" in error for error in errors))

def test_readme_outside_extra_files_fails(self):
    readmes = {"new-area/thing/README.md": block('implementation("dev.quokkify:thing:0.16.0")')}
    errors = readme_version_errors(readmes, "0.16.0", EXTRA)
    self.assertEqual(len(errors), 1)
    self.assertIn("not covered by extra-files", errors[0])

def test_missing_extra_files_entry_fails(self):
    readmes = {"data-utils/sql/README.md": block('testImplementation("dev.quokkify:sql:0.16.0")')}
    without_data_utils = [entry for entry in EXTRA if not entry["path"].startswith("data-utils/")]
    self.assertIn("not covered by extra-files", readme_version_errors(readmes, "0.16.0", without_data_utils)[0])

def test_version_outside_block_is_ignored(self):
    content = block('implementation("dev.quokkify:core:0.16.0")') + "\nKept since the 0.6.0 release.\n"
    self.assertEqual(readme_version_errors({"common-utils/core/README.md": content}, "0.16.0", EXTRA), [])
```

- [ ] **Step 2: Run the tests to verify they fail**

Run: `python3 -m unittest discover -s tools -p 'test_release_contract.py' -v`
Expected: FAIL with `ImportError: cannot import name 'readme_version_errors'`

- [ ] **Step 3: Implement `readme_version_errors` in `tools/release_contract.py`**

Line-based scan, the same way the generic updater reads the file: a line containing `x-release-please-start-version` opens a block, a line containing `x-release-please-end` closes it. Coordinate pattern: `dev\.quokkify:[a-z0-9-]+:` followed by a semver with optional pre-release. Coverage rule for an `extra-files` entry: without `glob` the path must be equal; a path of the form `<prefix>/**/README.md` with `"glob": true` covers any `README.md` below `<prefix>/`; string entries and other shapes cover nothing. Only files that contain at least one coordinate are checked.

- [ ] **Step 4: Run the tests to verify they pass**

Run: `python3 -m unittest discover -s tools -p 'test_release_contract.py' -v`
Expected: 11 tests, `OK`

- [ ] **Step 5: Commit**

```bash
git add tools/release_contract.py tools/test_release_contract.py
git commit -m "test: add module README version contract"
```

---

### Task 2: Switch README versions to release-please

**Files:**

- Modify: `.github/release-please/config.json` (add `extra-files` to the `.` package)
- Modify: every `README.md` under `common-utils/`, `data-utils/`, `integrations/` and `testng-extensions/README.md` that contains a `dev.quokkify:` coordinate (37 files on `origin/main`)
- Modify: `.github/renovate.json` (remove one custom manager and one package rule)
- Modify: `tools/release_contract.py` (`main()`)
- Modify: `.github/workflows/project-contract.yml` (one step)

**Interfaces:**

- Consumes: `readme_version_errors(readmes, version, extra_files)` from Task 1.

- [ ] **Step 1: Confirm the pinned release-please supports glob `extra-files`**

Run: `gh api "repos/googleapis/release-please-action/contents/package.json?ref=v5.0.0" --jq '.content' | base64 -d | grep '"release-please"'`
Then, for that release-please version tag: `gh api "repos/googleapis/release-please/contents/src/strategies/base.ts?ref=v<version>" -H "Accept: application/vnd.github.raw" | grep -n "extraFile.glob"`
Expected: a match. If there is none, stop and report: the config must then list every README explicitly, which changes the guard's coverage rule.

- [ ] **Step 2: Wire the guard into `main()` and run it to verify it fails**

In `main()`, build `readmes` from the already computed `git ls-files` list (every path whose file name is `README.md`), call `readme_version_errors(readmes, manifest["."], package.get("extra-files", []))`, and raise `SystemExit` with the messages joined by newlines when the list is not empty.

Run: `python3 tools/release_contract.py`
Expected: non-zero exit, one `outside a release-please block` line per coordinate.

- [ ] **Step 3: Add `extra-files` to `.github/release-please/config.json`**

The four entries from Global Constraints, as a sibling of `changelog-sections` in the `.` package.

- [ ] **Step 4: Add the markers to every module README**

Wrap the code fence that holds the coordinate:

````markdown
<!-- x-release-please-start-version -->

```kotlin
dependencies {
    implementation("dev.quokkify:core:0.16.0")
}
```

<!-- x-release-please-end -->
````

One block per fence. If a fence also holds a non-Q4J version, split the snippet so that version stays outside the block.

- [ ] **Step 5: Remove the Renovate manager**

From `.github/renovate.json` delete the `customManagers` entry described "Keep Q4J Maven Central coordinates in module documentation current" and the `packageRules` entry described "Update all Q4J module documentation examples together". Leave every other entry untouched; `validate.yml` asserts on the Selenium manager.

- [ ] **Step 6: Run the guard to verify it passes**

Run: `python3 tools/release_contract.py`
Expected: `release contract OK: ...`

- [ ] **Step 7: Prove the real updater rewrites exactly the coordinates**

In a scratch directory outside the repository, install the release-please version found in Step 1 and run its generic updater over every marked README with version `9.9.9`:

```js
const { Generic } = require("release-please/build/src/updaters/generic");
const { Version } = require("release-please/build/src/version");
const updated = new Generic({ version: Version.parse("9.9.9") }).updateContent(
  original,
);
```

Expected, per file: every `dev.quokkify:<module>:` coordinate now ends in `9.9.9`, and replacing `9.9.9` back with the manifest version reproduces the original content byte for byte. Do not write the result into the repository.

- [ ] **Step 8: Run the unit tests in CI**

In `.github/workflows/project-contract.yml`, directly after the step "Validate release and publication contracts", add:

```yaml
- name: Test release contract checks
  run: python -m unittest discover -s tools -p 'test_release_contract.py' -v
```

- [ ] **Step 9: Format and lint**

Run: `npx prettier --check .github/release-please/config.json .github/renovate.json .github/workflows/project-contract.yml docs/superpowers $(git diff --name-only origin/main -- '*README.md')`
Expected: `All matched files use Prettier code style!` (run `--write` on the listed files otherwise, then re-run Step 6).
Run: `actionlint .github/workflows/project-contract.yml` when `actionlint` is installed.
Expected: no output.

- [ ] **Step 10: Commit**

```bash
git add .github/release-please/config.json .github/renovate.json .github/workflows/project-contract.yml tools/release_contract.py docs/superpowers
git add -u '*README.md'
git commit -m "ci: update module README versions through release-please"
```

- [ ] **Step 11: After the branch is pushed (only when the user asks), dry-run release-please**

Run: `npx release-please@<version from Step 1> release-pr --dry-run --repo-url quokkify/q4j --token "$(gh auth token)" --config-file .github/release-please/config.json --manifest-file .github/release-please/manifest.json --target-branch <branch>`
Expected: the planned release PR lists the module READMEs among its updated files, or reports no release when the branch has no releasable commits. In the second case say so plainly: glob resolution against the GitHub tree is then verified only on the first real release PR after merge, and that PR must be checked for the README changes.
