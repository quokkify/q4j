# data-utils/nosql/mongodb

MongoDB helpers for test automation on the official sync driver, with type-safe [Querydsl](https://openfeign.github.io/querydsl/) queries and polling verification.

## Installation

Add the module from [Maven Central](https://central.sonatype.com/artifact/dev.quokkify/mongodb):

<!-- x-release-please-start-version -->

```kotlin
dependencies {
    testImplementation("dev.quokkify:mongodb:0.17.1")
    testAnnotationProcessor("io.github.openfeign.querydsl:querydsl-apt:7.7:general")
}
```

<!-- x-release-please-end -->

The module brings `dev.quokkify:testng` (`AbstractSteps`) transitively; do not declare it separately.

The annotation processor generates Q-classes (`QUser`, ...) for classes annotated with `@QueryEntity`.

## Entity

Every document class needs `@MongoDocument` with the collection name, `@QueryEntity`, and `@BsonId` on the id field:

```java
@MongoDocument("users")
@QueryEntity
public class User {

    @BsonId
    private ObjectId id;

    @BsonProperty("first_name")
    private String firstName;

    private int age;

    public User() {
    }

    // getters and setters
}
```

## Setup

```java
MongoFactory factory = new MongoFactory(MongoClients.create("mongodb://localhost:27017"), "db");
MongoDatabaseSteps steps = new MongoDatabaseSteps(factory);
```

## CRUD

```java
User user = new User();
user.setFirstName("Ann");

steps.save(user);                                        // the generated id is written back to the entity
steps.save(List.of(first, second));                      // an empty list does nothing
steps.update(user, Updates.set("age", 31));              // at least one update operation is required
steps.delete(user);                                      // deletes only this document
```

`Updates.set(...)` takes stored field names (for example `first_name`); only Querydsl paths are mapped from Java names.

`save` fails with `MongoWriteException` when a document with the same `_id` already exists. `update` and `delete` throw
`IllegalArgumentException` for an entity without `_id`.

## Type-safe queries

```java
QUser u = QUser.user;

List<User> adults = steps.selectQuery(u).where(u.age.goe(18)).fetch();
User ann = steps.selectQuery(u).where(u.firstName.eq("Ann")).fetchOne();
```

`fetchOne()` throws `NonUniqueResultException` when several documents match. Field names use the stored
`@BsonProperty` names, including fields of embedded objects. The no-arg `fetch()`, `fetchFirst()` and `fetchOne()` attach the query filter as JSON (`Mongo query`) to the
Allure report; other fetch variants are not instrumented. The attachment contains filter values, so avoid filtering on
secrets.

## Verification

```java
steps.verify()
    .withTimeout(Duration.ofSeconds(10))
    .hasDocument(() -> steps.selectQuery(u).fetch(), x -> "Ann".equals(x.getFirstName()))
    .doesNotHaveDocument(() -> steps.selectQuery(u).fetch(), x -> "Zed".equals(x.getFirstName()))
    .hasDocumentCount(() -> steps.selectQuery(u).fetch(), 1);
```

`hasDocumentCount` means at least that many documents. Polling a `selectQuery(...)` adds steps and attachments on every
poll; for long polls prefer `factory.collection(User.class).find(...)` inside the lambda.

## Limitations

- Annotations are supported on fields only.
- `PropertyNamingStrategy` is not supported.
- `DBRef` references are not supported.
- No aggregation or transactions.

## Migrating from morphia-legacy

The `dev.quokkify:morphia-legacy` module is removed. Replace its API as follows:

| Morphia (legacy)                                                             | `dev.quokkify:mongodb`                                                                            |
| ---------------------------------------------------------------------------- | ------------------------------------------------------------------------------------------------- |
| `@dev.morphia.annotations.Entity`                                            | `@MongoDocument("name")` + `@QueryEntity`                                                         |
| `@dev.morphia.annotations.Id`                                                | `@org.bson.codecs.pojo.annotations.BsonId`                                                        |
| `@Property`                                                                  | `@BsonProperty`                                                                                   |
| `@Embedded`                                                                  | `@QueryEmbeddable`                                                                                |
| `implements MongoEntityInterface` / `extends Identity`                       | declare your own `@BsonId ObjectId id`                                                            |
| `querydsl-apt:7.7:morphia` + `morphia-core`                                  | `querydsl-apt:7.7:general`                                                                        |
| `dev.quokkify.steps` / `dev.quokkify.verification`                           | `dev.quokkify.mongodb.steps` / `dev.quokkify.mongodb.verification`                                |
| `new NoSqlFactory(client, "db")` / `new NoSqlFactory(client, morphiaConfig)` | `new MongoFactory(client, "db")`                                                                  |
| `getNoSqlFactory()`                                                          | keep your own `MongoFactory` reference                                                            |
| `update(entity, List.of(UpdateOperators.set(f, v)))`                         | `update(entity, Updates.set(f, v))`                                                               |
| `selectDsl(Class)` + Morphia `Filters`                                       | `selectQuery(QEntity)` or `factory.collection(T.class).find(com.mongodb.client.model.Filters...)` |
| `selectQuery(EntityPath)` (Morphia)                                          | `selectQuery(EntityPath)`                                                                         |
| `delete(entity)`: deletes all documents of the class                         | `delete(entity)`: deletes this document                                                           |
