# Keep the monorepo and guard its layers (instead of a repository split)

Date: 2026-12-13. Status: approved direction; phases planned one at a time.
All facts below are read from `origin/main` at tag `v0.17.0`.

## Intent

The owner considered splitting q4j into six repositories (core, common-utils,
integrations, data-utils, archgate-rules, testng-extensions). Three independent
design candidates all concluded that the split does not pay today. The owner
chose to keep one repository, keep TestNG as the foundation layer of q4j, and
add what a split was expected to give: enforced boundaries, a compatible set
of versions for consumers, and faster CI.

## Evidence this design rests on

- 38 Gradle modules, one shared version, one release-please package, one
  maintainer.
- Of the last 300 non-merge commits, 50 touch a code area and 23 of those
  (46%) touch two or more top-level areas. After a split, each would be a
  chain of releases through Maven Central.
- The main-code module graph is already layered:
  `common-utils` → `testng-extensions` → `data-utils` and `integrations`.
  `testng-extensions` depends on `:common-utils:core` and
  `:common-utils:config`; no `common-utils` module depends on it outside test
  scope.
- Eight runtime modules declare `api project(":testng-extensions")` because
  their public steps classes extend `AbstractSteps`. This is a recorded
  decision (`docs/superpowers/specs/2026-11-11-testng-api-scope-design.md`,
  issue #825), guarded by `consumerSmoke`.
- Every module gets `testImplementation project(":testng-extensions")` from
  `gradle/dependencies.gradle`, so `common-utils` tests need
  `testng-extensions`. That is a test-scope cycle at the level of the proposed
  repositories.
- `integrations/selenide` has
  `testImplementation project(":integrations:selenide-proxy")`, and
  `selenide-proxy` has `api project(":integrations:selenide")`.
- The CI module matrix is hand-written lists in
  `.github/workflows/reusable-module-matrices.yml`.
- Modules are published one by one (`gradle/publishing.gradle`). No BOM module
  exists in `settings.gradle`.
- Architecture rules already run in every module through ArchGate
  (`gradle/archgate.gradle`, task `archgateCheck`, part of `check`). Q4J's own
  rules live in `:archgate-rules`, and the shared rule lists in
  `tools/archgate` and `tools/archgate-main`. ArchGate itself is a separate
  repository.

## Goals

- Consumers can import one artifact and get a compatible set of versions.
- The existing layering is enforced by the build, so it cannot silently
  regress.
- CI on a pull request builds and tests only what the change can affect.

## Non-goals

- Creating any new repository. `:archgate-rules` stays a module here: its
  rules are Q4J-specific.
- Independent versions per module. One version and one release train stay.
- A new top-level `core` module. `:common-utils:core` stays where it is.
- Moving `AbstractSteps` out of `testng-extensions`, or removing
  `testng-extensions` from the steps modules. The owner decided on 2026-12-13
  that TestNG stays the foundation layer; the decision of #825 stands.

## Anti-goals

- Any change that makes a consumer add or change a dependency declaration.
- Six copies of CI, release and Renovate configuration.
- Layer rules that live only in documentation.

## Approaches considered

1. **Keep the monorepo, guard its layers (chosen).** One repository, one
   version. No breaking release. Keeps atomic cross-area changes and a single
   release pipeline.
2. **Two repositories: foundation and everything else.** Right if the owner
   wants a stable 1.0 foundation with strict semver while integrations stay
   0.x. Every `core` or `config` change becomes release, wait for Maven
   Central, bump.
3. **Full six-way split.** The owner's original idea. Multiplies CI, release
   and dependency-update configuration by six for one maintainer, and turns
   almost half of the code changes into a release chain.

A variant of approach 1 that moved `AbstractSteps` into a TestNG-free module
and removed TestNG from the steps modules was designed and then dropped: it
would reverse #825 one release after consumers were told they could rely on
the transitive dependency.

## Design

Four independent phases. Each is its own plan and pull request, in this order.

### Phase 1: BOM

- A published `java-platform` module with artifact id `q4j-bom` that
  constrains every published q4j artifact to the release version.
- A build check proves the published BOM lists every published module at the
  project version, so a module added later cannot be left out.
- README and `docs/publishing.md` show `platform("dev.quokkify:q4j-bom:<v>")`
  as the default way to depend on q4j.
- Purely additive.

### Phase 2: layer rules in the build

- The rules run through the existing ArchGate wiring: new Q4J rules go into
  `:archgate-rules` and are listed in `tools/archgate` and
  `tools/archgate-main`, with fixtures and tests like the existing rules.
- What must fail the build:
  - main code of any `common-utils` module using types from
    `testng-extensions`, `data-utils` or `integrations`;
  - main code of `testng-extensions` using types from `data-utils` or
    `integrations`;
  - main code of any `data-utils` module using types from `integrations`.
- A declared but unused project dependency that breaks the same layering must
  also fail. ArchGate rules see classes, not Gradle declarations, so this part
  is a check on each module's resolved `runtimeClasspath` in the build, next
  to `verifyArchgateRuleList`. Test-scoped dependencies are always allowed.
- A violation message names the module, the offending type or dependency, and
  for a transitive dependency the path to it.

### Phase 3: selenide test cycle

- Tests in `integrations/selenide` that need the proxy move to
  `integrations/selenide-proxy`, and `selenide` drops
  `testImplementation project(":integrations:selenide-proxy")`.
- No published artifact changes.

### Phase 4: affected-only CI

- On pull requests, the module matrix is computed from changed paths plus the
  modules that depend on them, read from the Gradle project graph, instead of
  the hand-written lists.
- A change to shared build inputs (`gradle/`, `build.gradle`,
  `settings.gradle`, `tools/`, version catalog, workflows) selects every
  module.
- Pushes to `main` always run the full matrix.

### Revisit point

Look at the split again only if an area gains its own maintainer or needs its
own release cadence. The first candidate is `integrations/selenide*`. At that
point the `AbstractSteps` move becomes worth its breaking release, and
extraction uses `git filter-repo` to keep history and the `dev.quokkify`
coordinates.

## Left to the builder

- How the layer rules are expressed as ArchGate rules, and how each module's
  layer is derived (module path or package).
- How the affected-module set is computed in CI.

## Not verified

- CI duration and how it divides across modules.
- Whether ArchGate's rule API can express a rule that depends on which module
  is being checked. If it cannot, the layer rules need a change in the
  ArchGate repository first, and phase 2 grows.
