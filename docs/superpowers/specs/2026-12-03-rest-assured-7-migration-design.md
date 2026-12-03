# REST Assured 7 migration: Apache HttpClient 5 and a deprecated HttpClient 4 `HttpStatus`

Date: 2026-12-03. Parent: Renovate PR #928 (`renovate/major-7-rest.assured`, REST Assured 6.3.0 → 7.0.0).
Delivered as a child PR from `adopt/major-7-rest.assured` into the Renovate branch.

## Intent

Renovate PR #928 does not build. REST Assured 7 no longer ships a path engine or Apache HttpClient 4, and q4j
relied on both transitively. The owner wants q4j moved onto the new API rather than patched back to the old
shape: REST Assured 7 with `http-client-apache5`, HTTP status constants from HttpClient 5, and the HttpClient 4
`HttpStatus` deprecated for one release so consumers get a warning before their imports stop compiling.

Evidence (CI run 47079710831 on #928):

- `:integrations:rest-assured:compileJava` fails: `package org.apache.http does not exist`
  (`CustomExternalServiceLogFilter`), `package io.restassured.path.json.exception does not exist`,
  `package io.restassured.path.xml.exception does not exist`, `cannot access JsonPath` / `XmlPath`
  (`ResponseHelper`).
- `:archgate-rules:test` fails: `ClassNotFoundException: org.apache.http.HttpStatus` in
  `HttpStatusConstantRuleTest`.
- The other red jobs on #928 are `Could not GET https://repo.maven.apache.org/...` download failures and are
  not part of this work.

Source for every REST Assured statement below: `changelog.txt` at tag `rest-assured-7.0.0`
(<https://github.com/rest-assured/rest-assured/blob/rest-assured-7.0.0/changelog.txt>).

## Goals

1. `integrations/rest-assured` and `archgate-rules` build and pass their tests on REST Assured 7.0.0.
2. q4j sends requests through `io.rest-assured:http-client-apache5` (Apache HttpClient 5), not the new JDK
   default client.
3. `HttpStatusConstantRule` maps literals to `org.apache.hc.core5.http.HttpStatus`; q4j's own code and docs use
   that class.
4. Transition release: `org.apache.http.HttpStatus` still compiles for consumers, and `HttpStatusConstantRule`
   logs a warning for each import of it, naming the replacement, without treating it as a violation.
5. The changelog entry and READMEs tell consumers what to change and that HttpClient 4 leaves in the release
   after this one.

## Non-goals

- Adopting `RestAssuredClient`, `json-path-jayway`, or `ResponseSpecBuilder.setConfig(..)`. Useful, separate work.
- Removing `httpcore` 4. That is the follow-up release.
- Fixing the Maven Central download failures or the other Renovate PRs.
- Editing the Renovate configuration or template-owned files (`.github/renovate.json`, workflows, root `README.md`).

## Anti-goals

- A consumer's gate turning red on upgrade solely because of an old `HttpStatus` import. The transition release
  must stay green by default.
- Weakening or deleting tests to get a green build. A test that fails because behaviour changed is either fixed
  in the implementation or its expectation is updated with the changelog line that justifies it.
- Silent behaviour changes: every REST Assured 7 difference that reaches q4j's public behaviour is named in the
  PR body.

## Constraints

- Consumers get these libraries transitively through `dev.quokkify:rest-assured` (`api` dependencies), so what
  that module exports is the contract.
- ArchGate (0.3.0) sets severity per rule, not per finding, and the gate fails on `WARNING` and above by
  default, so `HttpStatusConstantRule` (`ERROR`) cannot report the old import as a finding without failing.
- q4j's rule lists (`tools/archgate`, `tools/archgate-main`) are internal build inputs and are not published.
  Consumers register rules themselves, so a new rule reaches only those who add it.
- `org.apache.hc.core5.http.HttpStatus` has the same `SC_*` names as the HttpClient 4 class (checked with
  `javap` on `httpcore5-5.4.4.jar`: `SC_OK`, `SC_BAD_REQUEST`, `SC_UNAUTHORIZED`, `SC_NOT_FOUND`,
  `SC_SERVICE_UNAVAILABLE`), so the rule's suggestions keep their wording.
- `http-client-apache5` 7.0.0 depends on `org.apache.httpcomponents.client5:httpclient5`, which brings
  `httpcore5`. No separate dependency is needed for the new constants in `integrations/rest-assured`.

## Approaches

How consumers learn that the old import is deprecated:

1. **Warning logged by `HttpStatusConstantRule` (picked).** The rule consumers already run logs one warning
   per old import and still passes. Reaches every consumer of the rule with no action on their side; the gate
   stays green. The notice is a log line, not a report entry.
2. **Separate INFO rule `DeprecatedHttpStatusImportRule`.** A proper report entry, but opt-in: rule lists are
   not published, so only consumers who read the changelog and register it would see anything. Picked first,
   then dropped for that reason.
3. **Both.** Widest reach, but two temporary mechanisms to remove one release later.
4. **Documentation only.** A consumer who does not read the changelog finds out when the next release stops
   compiling.
5. **Error inside `HttpStatusConstantRule`.** Gates go red on upgrade: a hard cut, not a transition.

The owner picked 1 once it was clear that a new rule would not reach consumers by default.

Decided earlier in the same conversation, by the owner:

- HTTP client: `http-client-apache5`, not the JDK default and not "keep HttpClient 4 behaviour by other means".
- Old `HttpStatus`: transition release (keep `httpcore` 4 for one release, then remove), not an immediate cut
  and not an open-ended coexistence.

## Design

### Dependencies

`gradle/libs.versions.toml`, all on the existing `rest-assured` version ref:

- `io.rest-assured:json-path-gpath`, `io.rest-assured:xml-path-gpath` — changelog: "REST Assured no longer
  includes a path engine or Groovy. Add io.rest-assured:json-path-gpath (and xml-path-gpath for XML and HTML)".
- `io.rest-assured:http-client-apache5` — changelog: "add io.rest-assured:http-client-apache5 ... and REST
  Assured uses it instead of the JDK client".
- `org.apache.httpcomponents:httpcore` (HttpClient 4 line) with its own version entry — changelog: "Add those
  libraries to your own build if your code uses them". Commented as deprecated and scheduled for removal.

`integrations/rest-assured/build.gradle`: the three REST Assured modules and `httpcore` 4 as `api`, because
`ResponseHelper` exposes path types and consumers compile against both `HttpStatus` classes. The duplicated
`jackson-datatype-jsr310` line is left alone (unrelated).

`archgate-rules/build.gradle`: `testRuntimeOnly` gets what holds `org.apache.hc.core5.http.HttpStatus`; the
comment is rewritten. Builder's call whether that is `http-client-apache5` or a direct `httpcore5` entry.

### `HttpStatusConstantRule`

- `HTTP_STATUS` becomes `org.apache.hc.core5.http.HttpStatus`.
- Javadoc, `EXPECTED_CONTRACT`, and the `UnableToVerifyError` text name the new class.
- Severity (`ERROR`), marker handling, violations, and suggestion format are unchanged.
- Fixture sources under `archgate-rules/src/test/resources/http-status-sources` switch to the new import, except
  the fixture the deprecation notice needs.

### Deprecation notice in `HttpStatusConstantRule`

- While verifying, the rule also looks for `import org.apache.http.HttpStatus` (single-type, or a static import
  of its members; a wildcard `org.apache.http.*` import is the builder's call) and logs one warning per
  occurrence: path, line, "replace with org.apache.hc.core5.http.HttpStatus; q4j removes the HttpClient 4 class
  in the next release".
- An old import is never a violation and never changes the rule's outcome: a source that is otherwise
  compliant still passes.
- It looks at the same sources the rule already checks (API-marked tests). My call: widening the rule's scope
  for a temporary notice is not worth it; the README covers the rest.
- Logging follows what the module and ArchGate already use; `NoConsoleOutputRule` forbids `System.out`. The
  builder first confirms that a warning logged from a rule is visible in the output of `archgateCheck` in a
  consumer-like run (the `integrations/rest-assured` module's own gate is the test bed). If it is swallowed,
  stop and report before building the rest: the picked approach would not deliver the notice.
- Tests: a compliant fixture with the old import passes and the warning is emitted; a fixture with the new
  import emits none.
- The code is marked as temporary, removed together with `httpcore` 4.
- q4j's own rule lists are not edited: no rule is added, so `verifyArchgateRuleList` is unaffected.
- `NoDeprecatedApiUsageRule` runs in q4j's shared list; confirm it reports nothing new once `httpcore` 4 is an
  `api` dependency.

### q4j code

- `CustomExternalServiceLogFilter`, `MockApiHelper`, `ApiTest`: import `org.apache.hc.core5.http.HttpStatus`.
- `ResponseHelper`: imports stay as they are (the packages are unchanged in `json-path-gpath` /
  `xml-path-gpath`); it compiles once the modules are on the classpath.
- Nothing else is refactored.

### REST Assured 7 behaviour changes to verify

Run the module's existing tests; for each failure, find the changelog line before changing anything.

- **Client selection.** Confirm requests go through Apache HttpClient 5 (REST Assured logs the client once at
  INFO through the `io.restassured` System.Logger).
- **Timeouts.** `ApiService.getRequestSpecification` and `SlowApiService` set `connectTimeout` / `readTimeout`.
  Timeouts now throw `ConnectionTimeoutException` / `ResponseTimeoutException`, both `SocketTimeoutException`s.
  `ConnectionTimeoutTest` must still pass.
- **Specifications.** `RequestSpecBuilder` / `ResponseSpecBuilder` no longer copy `RestAssured` static settings
  at creation, and sending no longer mutates the specification. q4j builds specs with an explicit base URI and
  config, so no change is expected.
- **Logging.** `ApiLogFilter` uses `io.restassured.internal.print.RequestPrinter` / `ResponsePrinter`. These are
  internal classes; if they moved or changed signature, adapt the call, do not replace the logging design.
- **SLF4J.** HttpClient 5 logs through SLF4J; the repo already manages `slf4j` 2.0.20. If a "no provider"
  warning appears in the module's tests, note it in the PR body rather than adding a dependency.
- **`allure-rest-assured`.** It is compiled against REST Assured 6. If its filter fails on 7, stop and report
  with the output; do not work around it.

### Documentation

- `integrations/rest-assured/README.md` and `archgate-rules/README.md`: new class name, the deprecation
  warning consumers will see, and the removal timing.
- `CHANGELOG.md` is generated by release-please from commit messages; do not edit it by hand. The consumer
  migration note goes into the commit body / PR "Release note" section.

### Delivery

- Branch `adopt/major-7-rest.assured` cut from the Renovate head `6d409dd445`, worked in a separate git worktree.
- Child PR into `renovate/major-7-rest.assured`, body ending with `<!-- adoption-base: 6d409dd445cb67f538feb6644a494e50bb58d2c1 -->`,
  plus a comment on #928. Merge order: child into parent, then parent into `main`.
- Conventional Commits. The transition keeps consumers compiling, so the type is `feat`, not `feat!`.
- Checks before the PR: `./gradlew :integrations:rest-assured:build :archgate-rules:build`, then the repo's
  full documented build. Tests that need Docker services follow the repo's own instructions.

## Settled during review

- The catalog already has `rest-assured = "7.0.0"` from Renovate, which also moves `json-schema-validator` to
  7.0.0; this change only adds entries.
- The HttpClient 4 class is third-party and cannot be annotated; the logged warning plus the docs are the whole
  deprecation.
- `allure-rest-assured` not working on REST Assured 7 is a stop condition. Bumping Allure is a separate decision
  for the owner.

## Left to the builder

- Exact `httpcore` 4 version (latest 4.4.x on Maven Central).
- Version-catalog alias names, following the file's existing style.
- Wildcard-import handling and wording of the deprecation warning.
- Task order, with one fixed point: the log-visibility check comes first.
- Commit split, as long as each commit builds.

## Follow-up (not in this change)

The release after this one: remove `httpcore` 4 and the deprecation notice in `HttpStatusConstantRule`, marked as breaking.
