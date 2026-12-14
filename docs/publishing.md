# 🚀 Publishing Q4J

> Publish every Q4J module as a signed, immutable Maven Central release.

- ✅ Maven group: `dev.quokkify`
- ✅ Java namespace: `dev.quokkify.*`
- ✅ Sources and Javadoc included for every library module (the BOM is POM-only)
- ✅ Every publication is signed
- ✅ Releases are validated against an existing Git tag
- ✅ Every green build of `dev` is published as `dev-SNAPSHOT`

---

## 🔐 One-time Central Portal setup

1. Sign in to the [Central Portal](https://central.sonatype.com/).
2. Confirm that the `dev.quokkify` namespace is verified through ownership of `quokkify.dev`.
3. Generate a Central Portal user token.
4. Create a GPG signing key and distribute its public key to a public keyserver.
5. Keep the GitHub environment named `maven-central` and restrict its **Deployment branches and tags** to the branches `dev` and `main`: snapshots deploy from `dev`, releases from `main`, and manual runs start from `dev`. Without that restriction, a workflow started from any branch can read the environment secrets.
6. Add the following environment secrets:

| Secret                           | Required        | Purpose                                |
| -------------------------------- | --------------- | -------------------------------------- |
| `MAVEN_CENTRAL_USERNAME`         | yes             | Username from the Central Portal token |
| `MAVEN_CENTRAL_PASSWORD`         | yes             | Password from the Central Portal token |
| `SIGNING_IN_MEMORY_KEY`          | yes             | ASCII-armored private GPG key          |
| `SIGNING_IN_MEMORY_KEY_PASSWORD` | when configured | Password protecting the signing key    |
| `SIGNING_IN_MEMORY_KEY_ID`       | no              | Explicit signing key ID                |

Never commit Central credentials or private signing material to the repository.

---

## 🤖 Release workflow

Q4J releases through the branch flow of the shared toolkit, described in the "Releasing" chapter of [ci-kit.md](ci-kit.md). Work lands on `dev`; `main` holds the last release.

1. Run the **Release** workflow on `dev`. It pushes `release/X.Y.Z` with the commit `chore(release): X.Y.Z` (the new `CHANGELOG.md` section and the module README versions) and opens the pull request `Release X.Y.Z` into `main`.
2. Review the notes and merge the pull request with a **merge commit**.
3. The push to `main` tags the merge commit `vX.Y.Z` and creates the GitHub Release.
4. The Release workflow then calls [Publish to Maven Central](../.github/workflows/publish-maven-central.yml) with the version, the tag and the tagged commit.
5. Only when publication succeeded does it open `back-merge/vX.Y.Z` into `dev`, which merges by itself.

If publication fails, the back-merge does not start. How to recover depends on whether the upload went through:

- **The upload did not finish** (the run failed before or during the upload, and the version is not on Central): open the failed Release run and choose **Re-run failed jobs**. Publication runs again, then the back-merge.
- **The version is already on Central** (the upload or the release went through before the job failed), or you published it with a manual run of **Publish to Maven Central** and the tag, for example `v0.2.0`: do not re-run the Release run. A re-run would upload the same version again, which Central rejects, and the back-merge stays skipped. Do the back-merge by hand as the "When a job fails" table of [ci-kit.md](ci-kit.md#when-a-job-fails) describes for a pending back-merge: create `back-merge/vX.Y.Z` at `origin/main` with an empty commit `chore(release): back-merge X.Y.Z`, push it, open its pull request into `dev` and merge it with a merge commit.

```text
Release run on main (or manual run with a tag)
        ↓
check out the tagged commit
        ↓
validate the stable X.Y.Z version and the vX.Y.Z tag
        ↓
check that the tag points at the checked-out commit
        ↓
validate the POMs and the Central Portal secrets
        ↓
build 38 module publications
        ↓
generate POM (+ JAR + sources + Javadoc for library modules)
        ↓
sign and publish one Central deployment
        ↓
release on Maven Central
```

The workflow rejects, before any Gradle task runs:

- a malformed, prerelease or missing tag;
- a tag that is not `v` followed by the release version;
- a tag that does not point at the checked-out commit;
- a tag on a commit that is not on `main`;

and, before the upload, missing Central Portal credentials or signing material. Two runs for the same tag never run at the same time.

---

## 🌙 Snapshots

After every green **Build modules** run for a push to `dev`, the publish workflow uploads that commit as `dev-SNAPSHOT` to the Central Portal snapshot repository. It publishes nothing when the build failed, ran for another branch or repository, or built a commit that is no longer the tip of `dev`. Snapshots never create tags or GitHub Releases, and a snapshot and a release never cancel each other.

Coordinates:

```text
dev.quokkify:<module>:dev-SNAPSHOT
```

Snapshots are not on Maven Central; add the snapshot repository:

```kotlin
repositories {
    mavenCentral()
    maven("https://central.sonatype.com/repository/maven-snapshots/") {
        mavenContent { snapshotsOnly() }
    }
}

dependencies {
    implementation(platform("dev.quokkify:q4j-bom:dev-SNAPSHOT"))
    implementation("dev.quokkify:core")
}
```

The `dev.quokkify` namespace must have snapshots enabled in the Central Portal (**Namespaces** → **Enable SNAPSHOTs**); otherwise the upload is rejected.

---

## 📦 Published coordinates

Every public artifact follows the same pattern:

```text
dev.quokkify:<module>:<version>
```

For example:

```text
dev.quokkify:core:0.2.0
dev.quokkify:testng:0.2.0
dev.quokkify:selenide:0.2.0
```

`dev.quokkify:q4j-bom:<version>` is a Maven BOM (`pom` packaging, no JAR). It aligns every other published artifact to the same version, so consumers import it once and declare modules without versions. Importing the BOM is the default way to depend on Q4J.

```kotlin
dependencies {
    implementation(platform("dev.quokkify:q4j-bom:<version>"))
    implementation("dev.quokkify:core")
}
```

```xml
<dependencyManagement>
    <dependencies>
        <dependency>
            <groupId>dev.quokkify</groupId>
            <artifactId>q4j-bom</artifactId>
            <version>VERSION</version>
            <type>pom</type>
            <scope>import</scope>
        </dependency>
    </dependencies>
</dependencyManagement>
```

After publication, the artifacts are available from Maven Central and searchable through [Central Search](https://central.sonatype.com/).

---

## 🧪 Local publication validation

Without `-Pversion`, builds use the version `dev-SNAPSHOT`. A release version is supplied only by the publish workflow.

Generate every Maven POM without contacting Central:

```bash
./gradlew generatePomFileForMavenPublication \
  --no-daemon --console=plain
```

Build the binary, sources, and Javadoc artifacts:

```bash
./gradlew assemble \
  --no-daemon --console=plain
```

List the aggregate publishing tasks:

```bash
./gradlew tasks --group publishing \
  --no-daemon --console=plain
```

The structural `nosql` parent project is not published. Every other configured Q4J module must have unique metadata in `gradle/module-metadata.gradle`.

---

## ⚠️ Immutability

Maven Central releases cannot be overwritten or removed as part of a normal correction workflow. If a released artifact is wrong, fix the source and publish a new version.
