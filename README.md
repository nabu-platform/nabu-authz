# Nabu authorization

`be.nabu:nabu-authz:1.0-SNAPSHOT` is an independent Java 21 library for Quarkus REST, Quarkus Security and Hibernate ORM. It does not depend on an authentication module or install a credential verifier. The library's bean archive discovers its CDI interceptor and Jakarta REST provider automatically; do not register them manually or replace provider discovery with an `Application` allowlist. It is verified on Quarkus 3.39.5 JVM fast-jar. Quarkus REST's asynchronous request suspension and Vert.x worker dispatch keep the synchronous JPA grant query off the event loop.

## Host setup

1. Add `be.nabu:nabu-authz` and your JDBC driver to the host. Map the application-owned grant entities in the default persistence unit. Use application migrations for backing tables/views; the library ships no schema or seed grants.
2. Configure authentication to establish a non-anonymous Quarkus `SecurityIdentity` whose principal name is the verified, stable **local subject UUID**. This default is appropriate only where the verifier owns that namespace; never publish an untrusted username or external subject string directly as that principal. For other identities, implement `be.nabu.authz.api.SubjectIdResolver` as a single CDI bean that resolves the authenticated identity to a trusted local UUID. A non-anonymous identity that cannot be mapped fails with `401`, not guest access. Verification and resolver infrastructure failures are not converted to authorization outcomes.
3. For guest routes, the host mechanism must report no verified identity for expected missing, expired or rejected credentials (for example, return a null item from a Quarkus HTTP authentication mechanism). If the host mechanism or HTTP policy short-circuits the request with its own challenge, it runs before this library; authz does not override it or swallow infrastructure errors. Do not put an authenticated-only host policy on a guest route.

### Grant mappings and endpoint admission

Implement exactly one interface from `be.nabu.authz.api` on each concrete JPA grant entity. All extend `Grant`, which exposes `String getPermission()`.

| Shape | Required basic Java/JPA attributes | Caller |
| --- | --- | --- |
| `RecordGrant` | `UUID contextId`, `UUID subjectId`, `String permission` | Verified subject |
| `GlobalGrant` | `UUID subjectId`, `String permission`; no `contextId` | Verified subject |
| `GuestRecordGrant` | `UUID contextId`, `String permission`; no `subjectId` | No verified subject |

Use non-null grant fields and stable JPA IDs. Physical tables use a single UUID primary key named `id`; views need a stable unique JPA row identity even when multiple rows match an authorization tuple. `contextId` must identify a record in the protected collection, not a parent or a role. See the fixture's [LocationGrant mapping](fixtures/quarkus/src/main/java/be/nabu/authz/fixture/persistence/LocationGrant.java), mapped to `grant_locations` with `context_id`, `subject_id` and `permission` columns.

Declare `@Has` directly on a concrete CDI-managed HTTP resource method. Each annotation binds one concrete entity class; there is no candidate discovery by interface, inferred collection, global fallback, or guest retry. Unknown or ambiguous grant types and missing or incompatible mappings fail startup for discovered methods. Mapping validation checks Java/JPA shape only: it does not verify which collection a view represents, the grant SQL's application semantics, or physical data constraints. The host owns those checks. Put guest and verified admission on separate routes, or explicitly branch between verified and guest predicates in host-authored selection at a route intended for both.

```java
@GET
@Path("/{id}")
@Has(permission = "location.read", grant = LocationGrant.class)
public LocationSummary read(@ContextId @PathParam("id") String id) {
	return locations.readRestricted(UUID.fromString(id), verifiedSubject.id());
}
```

Inject `be.nabu.authz.rest.VerifiedSubject` for blocking resource queries; `id()` returns `null` for anonymous callers. For an exact record grant, put `@ContextId` on one decoded `String` parameter with `@PathParam` or `@QueryParam` only. Defaults, encoded values and bean/body bindings are unsupported. A bound path variable must occur exactly once in the matched resource class and method templates and must not also appear in a locator template. Duplicate names in the directly declared class/method templates fail startup; the filter also denies a binding that is missing or ambiguous in the actual route. Missing, empty, malformed or repeated query values return `403` for an applicable caller; the resource argument must still identify the same UUID after REST binding. A route that never matches returns Quarkus's normal `404`. Omitting the annotation on a record or guest route means **any-record admission**: a grant with a non-null context must exist for that permission and, for authenticated records, that subject. It does not authorize another record. Global bindings never accept a context. A secure binding without a verified subject returns `401`; an applicable caller without a grant, or a verified caller at a guest-only binding, gets `403`.

### List and count are application queries

Bind `:subject` to a verified UUID (reject missing identity for authenticated selection) and `:permission` to the server's action, not request input. For guest selection use the guest entity and omit the subject predicate. Use the same restriction for page and count. For example, share this JPQL fragment:

```sql
from Location l
where l.city = :city and exists (
	select 1 from LocationGrant g
	where g.contextId = l.id and g.subjectId = :subject and g.permission = :permission
)
```

Use `select l` plus the fragment and `order by l.name, l.id`, then apply offset and limit. Use `select count(l)` plus the same fragment without order or pagination. `EXISTS` avoids duplicates from alternative grant paths. Point reads add `and l.id = :id` to scoped selection. Without the optional any-record `@Has` gate, a verified subject with no matching grants can receive an empty page and count zero; with the gate it receives `403` if no grant exists anywhere in the collection. After passing the gate, business filters may still produce an empty page. The [fixture resource](fixtures/quarkus/src/main/java/be/nabu/authz/fixture/rest/Locations.java) runs both forms.

`@Has` is HTTP admission, not a global Hibernate filter, a field-level policy, or a write guard. Host code must enforce projections, input allowlists and authorization and state checks in the write itself. Do not do business I/O in resource locators, constructors, pre-match filters or custom parameter converters in reliance on a later method gate. For discovered routes, `@Has` or `@ContextId` on a corresponding inherited or competing interface or superclass method fails startup, even if the concrete override declares its own policy. Move the authorization annotations to the concrete endpoint. Programmatic invocations are not supported. No role expansion, policy attributes, audit or assurance checks are installed by this library.

## Verification

Run `mvn verify` from this repository with JDK 21 and Maven 3.9. The packaged HTTP fixture starts child JVMs on random loopback ports and uses disposable in-memory H2; startup rejection tests also use in-memory H2, with Dev Services disabled. `mvn -B -o clean verify` passed 15 tests: 11 startup rejection tests and 4 HTTP tests against the packaged fixture, without manual authz registration. The startup tests cover grant shape and mapping errors, inherited and conflicting declarations, and duplicate bound path names. The fixture authentication mechanism is test-only. The isolated negative-test harness can emit an ArC indexing warning about its outer JUnit class; each test asserts the specific startup failure. The packaged fixture does not exercise subresource locator routes, a custom identity resolver, the Nabu authentication bridge, PostgreSQL, native images, external identity providers or browser routing. For development upgrades there is no library database migration; the host migrates its own grant relations.

Quarkus and the Jakarta APIs used here are open source; Quarkus is Apache-2.0, Hibernate ORM 7 uses Apache-2.0, and H2 is dual-licensed MPL-2.0/EPL-1.0. No paid provider is required.
