# Module README versions via release-please

## Intent

Module READMEs show the Maven coordinate of the current release
(`dev.quokkify:<module>:<version>`). The version must follow every release
without manual edits.

Today a Renovate regex manager looks each module up on Maven Central. Those
lookups are not cached for other Mend users, so they hit Central directly, and
when Central answers `429 Too Many Requests` to the shared Mend IP, Renovate
marks every grouped branch of the run as errored. The documentation update
should not depend on an external registry at all.

## Goals

- README versions change in the same commit that changes the release version.
- Renovate makes no `dev.quokkify:*` lookups on Maven Central.

## Non-goals

- Removing `429` for third-party artifacts. Renovate still fetches their
  metadata and POMs from Central, so an occasional errored run stays possible.
- Changing how releases are cut or published.

## Anti-goals

- A README that silently keeps an old version because it was never wired in.

## Approaches

1. **release-please `extra-files` (picked).** The release PR itself rewrites
   the READMEs. No external lookup, no extra PR per release. Cost: `main`
   shows the new version for the few minutes between the release and the
   Maven Central publication, and longer if publication fails.
2. **Renovate with the `github-releases` datasource.** A few lines of config
   and the current PR flow stays, but it keeps a separate PR per release and
   has the same "ahead of Central" window.
3. **A step in `publish-maven-central.yml`.** Documentation never runs ahead
   of Central, but it needs a custom script and write permissions in the
   workflow that holds the publishing secrets.
4. **Self-hosted Renovate.** Removes the shared IP, which also covers
   third-party artifacts, at the price of operating Renovate. Independent of
   the three above and not part of this change.

The first was picked because the version in the documentation and the release
version then cannot diverge, and nothing outside the repository is involved.

## Design

### release-please

Add to the `.` package in `.github/release-please/config.json`:

```json
"extra-files": [
  { "type": "generic", "path": "common-utils/**/README.md", "glob": true },
  { "type": "generic", "path": "data-utils/**/README.md", "glob": true },
  { "type": "generic", "path": "integrations/**/README.md", "glob": true },
  { "type": "generic", "path": "testng-extensions/README.md" }
]
```

The paths mirror the file patterns of the Renovate manager being removed.
`glob` is not in the release-please documentation; it was confirmed in the
source (`src/manifest.ts`, `src/strategies/base.ts`), where a glob on the root
package resolves from the repository root. The reusable workflow pins
`release-please-action` v5.0.0.

### READMEs

Wrap the installation snippet of each module README in block markers. They
are HTML comments, so they do not render:

````markdown
<!-- x-release-please-start-version -->

```kotlin
dependencies {
    implementation("dev.quokkify:core:0.7.0")
}
```

<!-- x-release-please-end -->
````

The generic updater rewrites the first semver-looking value on every line
between the markers, so the block must contain only Q4J coordinates, one per
line. READMEs mention other versions
elsewhere (for example `0.6.0` in `integrations/selenide/README.md`); those
stay outside the markers.

### Renovate

Remove from `.github/renovate.json`:

- the regex manager "Keep Q4J Maven Central coordinates in module
  documentation current";
- the package rule "Update all Q4J module documentation examples together".

### Guard

A check in the existing validation workflow fails when a
`dev.quokkify:<module>:<version>` coordinate in a module README is outside a
marker block or differs from `.github/release-please/manifest.json`. This
covers the anti-goal: a new README without markers is caught in its own PR.
This guard is a proposal, not something that was requested.

## Left to the builder

- Where the guard lives (Gradle task or script) and how it is wired into the
  validation workflow.
- Whether any README has more than one coordinate snippet.
- Verifying the result with a release-please dry run before merge.
