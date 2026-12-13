#!/usr/bin/env python3
"""Exercise the module README version contract."""
from __future__ import annotations

import sys
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))

from release_contract import prefixed_artifact_ids, prefixed_coordinates, readme_version_errors  # noqa: E402

EXTRA = [
    {"type": "generic", "path": "common-utils/**/README.md", "glob": True},
    {"type": "generic", "path": "data-utils/**/README.md", "glob": True},
    {"type": "generic", "path": "integrations/**/README.md", "glob": True},
    {"type": "generic", "path": "testng-extensions/README.md"},
]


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
    def test_marked_coordinate_at_manifest_version_passes(self):
        readmes = {"common-utils/core/README.md": block('implementation("dev.quokkify:core:0.16.0")')}
        self.assertEqual(readme_version_errors(readmes, "0.16.0", EXTRA), [])

    def test_two_coordinates_in_one_block_pass(self):
        readmes = {
            "integrations/tms/testng/README.md": block(
                'testImplementation("dev.quokkify:tms-testng:0.16.0")',
                'testImplementation("dev.quokkify:testplanit:0.16.0")',
            )
        }
        self.assertEqual(readme_version_errors(readmes, "0.16.0", EXTRA), [])

    def test_exact_path_entry_covers_its_readme(self):
        readmes = {"testng-extensions/README.md": block('testImplementation("dev.quokkify:testng:0.16.0")')}
        self.assertEqual(readme_version_errors(readmes, "0.16.0", EXTRA), [])

    def test_readme_without_coordinates_is_ignored(self):
        readmes = {"README.md": "# Q4J\n\nVersion 1.2.3 notes"}
        self.assertEqual(readme_version_errors(readmes, "0.16.0", EXTRA), [])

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
        errors = readme_version_errors(readmes, "0.16.0", EXTRA)
        self.assertEqual(len(errors), 1)
        self.assertIn("0.17.0-rc.1", errors[0])
        self.assertIn("expected 0.16.0", errors[0])

    def test_unmarked_prerelease_coordinate_fails(self):
        readmes = {"common-utils/core/README.md": 'implementation("dev.quokkify:core:0.17.0-rc.1")\n'}
        errors = readme_version_errors(readmes, "0.16.0", EXTRA)
        self.assertEqual(len(errors), 1)
        self.assertIn("outside a release-please block", errors[0])

    def test_third_party_version_inside_block_fails(self):
        readmes = {
            "common-utils/core/README.md": block(
                'implementation("dev.quokkify:core:0.16.0")',
                'implementation("org.assertj:assertj-core:3.27.3")',
            )
        }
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
        self.assertIn("new-area/thing/README.md", errors[0])
        self.assertIn("not covered by extra-files", errors[0])

    def test_missing_extra_files_entry_fails(self):
        readmes = {"data-utils/sql/README.md": block('testImplementation("dev.quokkify:sql:0.16.0")')}
        without_data_utils = [entry for entry in EXTRA if not entry["path"].startswith("data-utils/")]
        errors = readme_version_errors(readmes, "0.16.0", without_data_utils)
        self.assertEqual(len(errors), 1)
        self.assertIn("not covered by extra-files", errors[0])

    def test_glob_path_without_glob_flag_covers_nothing(self):
        readmes = {"data-utils/sql/README.md": block('testImplementation("dev.quokkify:sql:0.16.0")')}
        literal = [{"type": "generic", "path": "data-utils/**/README.md"}]
        errors = readme_version_errors(readmes, "0.16.0", literal)
        self.assertEqual(len(errors), 1)
        self.assertIn("not covered by extra-files", errors[0])

    def test_two_versions_on_one_line_in_block_fail(self):
        line = 'implementation("dev.quokkify:core:0.16.0"); implementation("dev.quokkify:testng:0.16.0")'
        errors = readme_version_errors({"common-utils/core/README.md": block(line)}, "0.16.0", EXTRA)
        self.assertEqual(len(errors), 1)
        self.assertIn("only the first version on a line", errors[0])

    def test_third_party_block_in_readme_without_coordinates_fails(self):
        readmes = {"integrations/reportportal/README.md": block('implementation("org.assertj:assertj-core:3.27.3")')}
        errors = readme_version_errors(readmes, "0.16.0", EXTRA)
        self.assertEqual(len(errors), 1)
        self.assertIn("3.27.3", errors[0])

    def test_unclosed_block_in_readme_without_coordinates_fails(self):
        content = "# Module\n\n<!-- x-release-please-start-version -->\n\nSee the catalog.\n"
        errors = readme_version_errors({"integrations/reportportal/README.md": content}, "0.16.0", EXTRA)
        self.assertEqual(len(errors), 1)
        self.assertIn("unclosed", errors[0])

    def test_version_outside_block_is_ignored(self):
        content = block('implementation("dev.quokkify:core:0.16.0")') + "\nKept since the 0.6.0 release.\n"
        self.assertEqual(readme_version_errors({"common-utils/core/README.md": content}, "0.16.0", EXTRA), [])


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


if __name__ == "__main__":
    unittest.main()
