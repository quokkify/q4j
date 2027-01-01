# ☕ Q4J

Generated with `quokkify/ci-kit` at `v2.12.4`. Run `copier update` to apply future template changes; Renovate updates workflow version references independently.

- ✅ Pick only the modules your project needs
- ✅ Keep test infrastructure under one `dev.quokkify` namespace
- ✅ Connect TestNG, Selenide, REST Assured, databases, messaging, and reporting
- ✅ Publish signed releases to Maven Central
- ✅ Build on Java 21 without adopting a monolithic framework

[![GitHub release](https://img.shields.io/github/v/release/quokkify/q4j)](https://github.com/quokkify/q4j/releases)
[![Tests](https://img.shields.io/github/actions/workflow/status/quokkify/q4j/test.yml?branch=main&label=tests)](https://github.com/quokkify/q4j/actions/workflows/test.yml)
[![Java 21](https://img.shields.io/badge/Java-21-ED8B00?logo=openjdk&logoColor=white)](https://openjdk.org/projects/jdk/21/)
[![License: MIT](https://img.shields.io/badge/License-MIT-blue.svg)](LICENSE)

---

## ⚡ Quick start

Import the Q4J BOM once, then add modules from Maven Central without versions. The BOM aligns every Q4J module to the same release.

**Gradle Kotlin DSL**

```kotlin
dependencies {
    implementation(platform("dev.quokkify:q4j-bom:<version>"))
    implementation("dev.quokkify:core")
    testImplementation("dev.quokkify:testng")
}
```

**Gradle Groovy DSL**

```groovy
dependencies {
    implementation platform("dev.quokkify:q4j-bom:<version>")
    implementation "dev.quokkify:rest-assured"
}
```

**Maven**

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

<dependencies>
    <dependency>
        <groupId>dev.quokkify</groupId>
        <artifactId>selenide</artifactId>
    </dependency>
</dependencies>
```

You can also add a single module with an explicit version and no BOM.

**Gradle Kotlin DSL**

```kotlin
dependencies {
    implementation("dev.quokkify:core:<version>")
    testImplementation("dev.quokkify:testng:<version>")
}
```

**Gradle Groovy DSL**

```groovy
dependencies {
    implementation "dev.quokkify:rest-assured:<version>"
}
```

**Maven**

```xml
<dependency>
    <groupId>dev.quokkify</groupId>
    <artifactId>selenide</artifactId>
    <version>VERSION</version>
</dependency>
```

Replace `<version>` or `VERSION` with a published Q4J release.

---

## 📦 What Q4J does

```text
test code
    ↓
choose q4j modules
    ↓
reuse configuration, steps, clients, and verifiers
    ↓
exercise browser, API, database, queue, or reporting system
    ↓
produce a clear test result
```

| Need                  | Add                       | Result                                              |
| --------------------- | ------------------------- | --------------------------------------------------- |
| Shared test utilities | `core`                    | Formatting, generation, models, and reusable APIs   |
| TestNG lifecycle      | `testng`                  | Listeners, retries, annotations, and extensions     |
| Browser automation    | `selenide`                | Components, page workflows, and browser services    |
| API automation        | `rest-assured`            | Requests, filters, steps, and response verification |
| Database verification | `sql`, `mongodb`, `redis` | Persistence helpers and reusable assertions         |
| Messaging             | `kafka`, `rabbitmq`       | Producers, consumers, steps, and verifiers          |
| Test management       | `jira-*`, `testrail-*`    | Ticket and test-case lifecycle integrations         |
| Reporting             | `reportportal-*`          | ReportPortal services and TestNG listeners          |

---

## 🧩 Module catalog

Every public module uses the same Maven group:

```text
dev.quokkify:<artifact>:<version>
```

### 🧱 Foundation

| Artifact         | Purpose                                                          |
| ---------------- | ---------------------------------------------------------------- |
| `q4j-bom`        | Bill of materials that aligns the versions of all Q4J modules    |
| `core`           | Shared types, formatting, generators, and utility APIs           |
| `config`         | Typed configuration and locale providers                         |
| `testng`         | TestNG listeners, retries, annotations, and lifecycle extensions |
| `archgate-rules` | Q4J-specific ArchGate architecture rules                         |
| `awaitility`     | Polling and timeout abstractions                                 |
| `reflection`     | Classpath scanning and reflection utilities                      |
| `files`          | Files, archives, locking, and local resources                    |
| `html`           | HTML parsing and HTML tag/attribute name constants               |
| `jwt`            | JWT models, generators, and formatting                           |
| `crypto`         | Encryption, key, and digital-signature utilities                 |
| `ssh`            | SSH execution and port forwarding                                |

### 🗂️ Data formats

| Artifact          | Purpose                                       |
| ----------------- | --------------------------------------------- |
| `jackson-support` | Shared Jackson dependencies and configuration |
| `jackson-json`    | JSON mapping and JSON Pointer utilities       |
| `jackson-yaml`    | YAML parsing and resource providers           |
| `jackson-xml`     | XML parsing and conversion                    |
| `jackson-csv`     | CSV parsing and conversion                    |

### 🗄️ Data access

| Artifact  | Purpose                                                                |
| --------- | ---------------------------------------------------------------------- |
| `sql`     | SQL, JPA, persistence, and database verification                       |
| `mongodb` | MongoDB helpers on the official driver with type-safe Querydsl queries |
| `redis`   | Redis operations and verification                                      |

### 🔌 Test integrations

| Artifact                | Purpose                                     |
| ----------------------- | ------------------------------------------- |
| `rest-assured`          | REST Assured API testing                    |
| `selenide`              | Browser automation with Selenide            |
| `selenide-proxy`        | Proxy and HAR support for Selenide          |
| `selenide-grid`         | Selenium Grid support for Selenide          |
| `selenide-flutter`      | Flutter apps (experimental, not on Central) |
| `kafka`                 | Kafka producers, consumers, and assertions  |
| `rabbitmq`              | RabbitMQ integration testing                |
| `tyrus`                 | WebSocket testing with Tyrus                |
| `jira-core`             | Jira client and ticket abstractions         |
| `jira-testng`           | Jira integration for TestNG                 |
| `jira-tms`              | Jira ticket sources for TMS workflows       |
| `tms-core`              | TMS provider contract and ticket sources    |
| `tms-testng`            | TestNG listener for the configured TMS      |
| `testplanit`            | TestPlanIt integration                      |
| `testrail-core`         | TestRail API models and services            |
| `testrail-testng`       | TestRail lifecycle integration for TestNG   |
| `reportportal-core`     | ReportPortal configuration and API services |
| `reportportal-testng`   | ReportPortal listeners for TestNG           |
| `reportportal-testrail` | TestRail descriptions for ReportPortal      |

> `nosql` is an internal Gradle parent project and is not published.

---

## 🧪 Common setups

<details>
<summary>🌐 Browser automation</summary>

```kotlin
dependencies {
    testImplementation("dev.quokkify:testng:<version>")
    testImplementation("dev.quokkify:selenide:<version>")
}
```

Add `selenide-proxy` when a test needs proxy or HAR support, or `selenide-grid` for Selenium Grid integration.

</details>

<details>
<summary>🔗 API automation</summary>

```kotlin
dependencies {
    testImplementation("dev.quokkify:testng:<version>")
    testImplementation("dev.quokkify:rest-assured:<version>")
    testImplementation("dev.quokkify:jackson-json:<version>")
}
```

Use Q4J request services, filters, steps, and verifiers while keeping project-specific API clients in the consuming test project.

</details>

<details>
<summary>🗄️ Database and messaging checks</summary>

```kotlin
dependencies {
    testImplementation("dev.quokkify:sql:<version>")
    testImplementation("dev.quokkify:redis:<version>")
    testImplementation("dev.quokkify:kafka:<version>")
}
```

Choose only the systems exercised by the test suite. Each integration is published independently.

</details>

<details>
<summary>📊 Reporting and test management</summary>

```kotlin
dependencies {
    testImplementation("dev.quokkify:reportportal-testng:<version>")
    // Test management: one provider only. TestPlanIt shown here;
    // TestRail uses testrail-testng instead (it brings tms-testng).
    // Two providers fail the build on the dev.quokkify:tms-provider capability.
    testImplementation("dev.quokkify:tms-testng:<version>")
    testImplementation("dev.quokkify:testplanit:<version>")
    testImplementation("dev.quokkify:jira-testng:<version>")
}
```

The integration modules connect test lifecycle events to ReportPortal, TestRail, TestPlanIt, and Jira without forcing those systems into the Q4J core. A project connects exactly one TMS provider (`testrail-testng` or `testplanit`) and registers `dev.quokkify.tms.listeners.TmsListener`; see [`tms-testng`](integrations/tms/testng/README.md).

</details>

---

## 🧠 Design principles

- **Modular first** — no umbrella dependency that silently imports every integration.
- **Stable coordinates** — public artifacts follow `dev.quokkify:*`.
- **One source namespace** — Java APIs live under `dev.quokkify.*`.
- **Integration at the edges** — vendor-specific clients stay outside the core modules.
- **Testable releases** — compilation, Checkstyle, SpotBugs, integration matrices, and publication metadata are validated in CI.

---

## 🚀 Publishing

Stable releases are signed and published through the Central Publisher Portal. Every green build of `dev` is also published as `dev-SNAPSHOT` to the Central Portal snapshot repository.

```text
release tag on main
      ↓
validate tag and version
      ↓
build POM + JAR + sources + Javadoc
      ↓
sign all publications
      ↓
publish and release on Maven Central
```

See [Maven Central publishing](docs/publishing.md) for namespace verification, required secrets, the release workflow and snapshots.

---

## 🔍 Project documentation

- [Maven Central publishing](docs/publishing.md)
- [ReportPortal integration](integrations/reportportal/README.md)
- [RabbitMQ integration](integrations/rabbitmq/README.md)
- [Selenide Flutter (experimental)](docs/selenide-flutter/README.md)
- [Release history](CHANGELOG.md)

---

## 💻 Local development

Compile and run static checks:

```bash
./gradlew check assemble --no-daemon --console=plain
```

`check` includes `archgateCheck`, the [ArchGate](https://github.com/quokkify/archgate) architecture gate of every
module with Java code; the ArchGate plugin needs Gradle to run on JDK 21 or newer. Run it alone with
`./gradlew archgateCheck`; the rules and how to change them are described in
[archgate-rules](archgate-rules/README.md).

Generate and inspect Maven publication metadata without publishing:

```bash
./gradlew generatePomFileForMavenPublication --no-daemon --console=plain
```

Integration tests may require their corresponding external service or Docker Compose profile.

---

## 🤝 Contributing

Issues and pull requests are welcome. Keep changes focused on one module or shared concern and include the relevant Gradle verification output.

---

## 📄 License

Q4J is available under the [MIT License](LICENSE).
