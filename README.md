# Nabu authorization

`be.nabu:nabu-authz:1.0-SNAPSHOT` is an optional Java 21 library for Quarkus REST, Quarkus Security and Hibernate ORM. It checks HTTP admission against application-owned grants without depending on an authentication module or installing a credential verifier. The integration is implemented and tested in-module and remains under review as a snapshot; host deployment checks and the optional audit proposal are separate from verified library behavior.

## Build and use

With JDK 21 and Maven 3.9, run `mvn clean verify` from this repository. No other Nabu checkout is required. Run `mvn install` to make `be.nabu:nabu-authz:1.0-SNAPSHOT` available to a local host build. This is the source snapshot coordinate, not a published release. See [verification](#quarkus-integration-and-verification) for what the tests cover.

## Host setup

1. Add `be.nabu:nabu-authz` and your JDBC driver. Map your entities as described in [Java contracts and JPA mappings](#java-contracts-and-jpa-mappings) and manage the backing tables or views with application migrations. The library ships no schema, migrations or seed grants.
2. Configure credential verification and trusted UUID mapping as described in [Verified identity](#verified-identity). On guest routes, let requests without verified identity reach authorization: do not configure an authenticated-only host policy there. For example, a Quarkus HTTP authentication mechanism can return a null item for expected missing, expired or rejected credentials.
3. Keep automatic provider discovery and follow the [REST admission contract](#rest-admission-and-response-contract). Use [explicit query scope](#explicit-query-scope) for application reads and [guard writes in the application](#attributes-field-access-and-writes).

## Agreed baseline

### Module boundary

Authentication establishes identity and may establish assurance; neither grants application access. The host owns grant mappings, scoped queries and policy beyond admission. The library does not install role expansion, policy attributes, decision audit or assurance checks.

### Verified identity

The library consumes the host's Quarkus `SecurityIdentity`. Authorization distinguishes two caller states:

| Caller state | Authorization scope |
| --- | --- |
| Verified subject | Use the applicable authenticated record or global scope. Never fall back to guest grants. |
| Guest (no verified subject) | Use guest scope only for an explicitly guest-enabled operation. A subject-required operation returns `401`. |

Missing, malformed, expired or rejected credentials that yield no verified subject all have the same guest state if the request reaches authorization. This does not accept an invalid credential: never use any claim from a rejected credential as identity or assurance, and never derive a subject UUID from an arbitrary principal name or request value. Infrastructure failures during identity resolution propagate as errors, not as no-subject results. Host authentication may reject a request before it reaches authorization and owns that response.

By default, the principal name of a non-anonymous identity must be the verified, stable local subject UUID. Use this default only if the host verifier controls that UUID namespace. Otherwise supply one CDI bean implementing [`SubjectIdResolver`](src/main/java/be/nabu/authz/api/SubjectIdResolver.java), whose `resolve(SecurityIdentity)` maps the authenticated identity to a trusted local UUID. A non-anonymous identity that cannot be mapped returns `401`, not guest access. For application queries in a blocking resource, inject [`VerifiedSubject`](src/main/java/be/nabu/authz/rest/VerifiedSubject.java): `id()` returns the request's resolved UUID or `null` for anonymous callers.

The optional `nabu-authn-quarkus` authentication bridge is one compatible identity source: it returns no identity for missing or unusable credentials and uses the local subject UUID as the verified principal name. It is not a dependency of this library. No credential inspection, proof of credential absence or three-state adapter is required by authorization. The principal does not carry assurance; if needed, the host enforces assurance separately.

### Application-owned grant relations

Each protected entity collection exposes an application-owned SQL query interface named `grant_<entities>`, for example `grant_invoices`. The authenticated record grant uses three authorization fields; it does not prescribe how the application stores or derives the rows.

| Column | Meaning |
| --- | --- |
| `context_id` | ID of the protected record in this entity collection, not the ID of the source role, parent or delegation. |
| `subject_id` | ID of the subject receiving the permission. |
| `permission` | Application-defined action on the protected record. |

A subject has a permission on a record if at least one grant row matches all three values. A direct grant and an inherited grant are alternative paths to the same allow. An absent match denies; the base relation has no deny rows, precedence rules or requirement to enumerate how a match was derived. Applications own role membership and expansion, inheritance, delegation rules, and whether to compute grants at query time or materialize them. Where materialization is used, the application also owns how grant changes and revocations become visible.

Two other grant scopes have their own relations:

| Relation | Scope | Authorization fields |
| --- | --- | --- |
| `grant_global` | One relation per application for actions not tied to a record. | `subject_id`, `permission` |
| `grant_guest_<entities>` | Per protected entity collection for guest access, for example `grant_guest_locations`. | `context_id`, `permission` |

Match every field in the applicable relation. Required grant fields are non-null; null is never a wildcard for any record, subject or permission. Global scope comes from `grant_global`, not a record grant with a null `context_id`. Guest scope comes from the guest relation, not a record grant with a null `subject_id`.

A guest grant applies only when there is no verified subject and the operation explicitly enables guest access. A public operation governed by these grants explicitly enables guest access and must also authorize verified subjects through the authenticated scope if it serves them. A verified subject uses only the authenticated path, even if a guest grant would allow the request. Guest enablement does not bypass grant checks.

### Java contracts and JPA mappings

The interfaces live in `be.nabu.authz.api`. `Grant` defines `String getPermission()`. Its subinterfaces expose only the UUIDs meaningful to their scope:

| Interface | Additional getters |
| --- | --- |
| `RecordGrant` | `UUID getContextId()`, `UUID getSubjectId()` |
| `GlobalGrant` | `UUID getSubjectId()` |
| `GuestRecordGrant` | `UUID getContextId()` |

The application maps each grant relation to a concrete entity in the default persistence unit. The entity implements exactly one grant subinterface and its class is bound explicitly to the endpoint. The library rejects unknown or ambiguous grant shapes, missing entities and incompatible mappings for discovered bindings. The required basic JPA attributes are `permission` (`String`), plus `subjectId` and/or `contextId` (`UUID`) as defined by the shape. A global entity must not map `contextId`; a guest entity must not map `subjectId`. The library does not choose candidates by interface or fall back to another scope. Validation checks Java/JPA shape only. It does not verify which collection a view represents, the grant SQL's application semantics, or physical data constraints; the host owns those checks.

JPA identity is separate from the authorization fields. A read-only view can use its match tuple as JPA identity only when it guarantees a stable, unique tuple per row. Otherwise the mapping needs a stable unique row ID, not a row number or a value generated on read. Physical tables, including materialized grant tables, use a single UUID primary key named `id`. See the test application's [`LocationGrant` mapping](src/test/java/be/nabu/authz/fixture/persistence/LocationGrant.java), mapped to `grant_locations` with `context_id`, `subject_id` and `permission` columns.

### Explicit query scope

Grant filtering is opt-in per query, not a global Hibernate filter. An application can deliberately run unrestricted integration or batch queries when the job is authorized to do so, or apply the same restriction under a supplied execution identity. A restricted path must never switch to an unrestricted query because there is no verified subject. On a guest-enabled path, apply the guest restriction for a guest rather than dropping the grant predicate; otherwise require a verified subject.

A restricted query must compose the grant test with arbitrary application business filters in the database. A correlated `EXISTS` is the natural shape: match `context_id` to the record, bind the server's action as the permission (never request input), and bind the verified subject when using the authenticated record relation. Omit the subject predicate for guest selection against the guest relation. Multiple matching paths must not produce duplicate protected records. Apply the same restrictions to the page and its count, and perform sorting and paging in the database over the authorized result, not over an unrestricted page. A point lookup adds the target ID to the same selection; it does not use a looser permission test. Use a deterministic ordering for pages, with a record ID tie-breaker where needed.

For example, share this JPQL fragment between the list and count:

```sql
from Location l
where l.city = :city and exists (
	select 1 from LocationGrant g
	where g.contextId = l.id and g.subjectId = :subject and g.permission = :permission
)
```

Use `select l` plus the fragment and `order by l.name, l.id`, then apply offset and limit. Use `select count(l)` plus the same fragment without order or pagination. The [test resource](src/test/java/be/nabu/authz/fixture/rest/Locations.java) runs both forms.

### REST admission and response contract

`@Has` is HTTP admission, not a row filter, field policy or write guard.

Declare `@Has` directly on a concrete CDI-managed HTTP resource method. The grant class selects the scope; a binding cannot combine guest and verified grants. Use separate routes or explicit scope-specific selection in application code if an operation serves both caller states. Class-level `@Has`, resource-locator bindings and programmatic invocations are not supported. For discovered routes, `@Has` or `@ContextId` on a corresponding inherited or competing interface or superclass method fails startup, even when the concrete override declares its own policy.

For authenticated or guest record scope, bind the exact target using one decoded `String` parameter annotated with `@ContextId` and either `@PathParam` or `@QueryParam`. Defaults, encoded values and bean/body bindings are unsupported. A bound path variable must occur exactly once in the matched resource class and method templates and must not also appear in a locator template. Duplicate names in directly declared class/method templates fail startup; a missing or ambiguous binding in the actual route is denied. For an applicable caller, missing, empty, malformed or repeated query values return `403`, never a broader grant check. The CDI interceptor also checks that the actual method argument still identifies the admitted UUID after REST parameter conversion. A path that does not match a route retains Quarkus's normal `404`.

```java
@GET
@Path("/{id}")
@Has(permission = "location.read", grant = LocationGrant.class)
public LocationSummary read(@ContextId @PathParam("id") String id) {
	return locations.readRestricted(UUID.fromString(id), verifiedSubject.id());
}
```

Omitting `@ContextId` on a record binding means **any-record admission**: require a grant with a non-null context for the permission in that collection and, for authenticated records, the verified subject. Global bindings never accept a context.

| Outcome at the authorization boundary | HTTP result |
| --- | --- |
| No verified subject on a subject-required operation, regardless of credential presence or validity | `401` |
| No applicable grant, an unsatisfied declared context binding for an applicable caller, or a verified subject at a guest-only binding | `403` |
| An admitted list has no authorized rows matching its business filters | `200 []` |
| Infrastructure failure during identity resolution or authorization | Server error (`5xx`), not guest processing |

Any-record admission is an optional yes/no gate, not a list predicate or permission on another record. An application list that uses only scoped selection can return `200 []` and count zero when there are no matching grants in the applicable caller scope; a list that also declares any-record admission returns `403` if that gate fails. Neither list mode requires a global grant.

### Worked example: reading locations

An application grants `location.read` through two independent paths. An ordinary organisation membership gives its subject the permissions of its role within that customer and organisation. Separately, membership in a `field_operator` subject group gives its subject read access to locations whose postcode the group covers within the same customer and organisation. The group path does not require an ordinary organisation membership. The tables here are application-owned, not a platform role or group schema.

```sql
CREATE VIEW grant_locations (context_id, subject_id, permission) AS
SELECT location.id, membership.subject_id, role_permission.permission
FROM locations AS location
JOIN organisation_memberships AS membership
	ON membership.customer_id = location.customer_id
	AND membership.organisation_id = location.organisation_id
JOIN role_permissions AS role_permission
	ON role_permission.role_id = membership.role_id
	AND role_permission.permission = 'location.read'
UNION
SELECT location.id, membership.subject_id, 'location.read'
FROM locations AS location
JOIN subject_groups AS subject_group
	ON subject_group.customer_id = location.customer_id
	AND subject_group.organisation_id = location.organisation_id
	AND subject_group.name = 'field_operator'
JOIN subject_group_memberships AS membership
	ON membership.subject_group_id = subject_group.id
JOIN subject_group_postcodes AS coverage
	ON coverage.subject_group_id = subject_group.id
	AND coverage.postcode = location.postcode;
```

The application explicitly writes the authorization predicate into its Brussels list query. It binds `:subject_id` from verified server-side identity (this query requires a verified subject) and `:permission` to the operation's `location.read` action, not to client input. The target of the check is each candidate `location.id`.

```sql
SELECT location.*
FROM locations AS location
WHERE location.city = 'Brussels'
	AND EXISTS (
		SELECT 1
		FROM grant_locations AS grant_row
		WHERE grant_row.context_id = location.id
			AND grant_row.subject_id = :subject_id
			AND grant_row.permission = :permission
	)
ORDER BY location.name, location.id
LIMIT :page_size OFFSET :page_offset;
```

Use the same `WHERE` clause for the count. The view's `UNION` guarantees unique grant triples; `EXISTS` does not require that guarantee.

### Attributes, field access and writes

**Attributes stay in application SQL in v1.** Resolve record attributes and grant-path conditions in the grant query or in explicit scoped SQL with typed, bound inputs. Keep path conditions under one existential witness: a delegation for cost center A up to EUR 100 and another for B up to EUR 1,000 do not authorize EUR 500 for A. Check ownership against the record's owner, not the grant's recipient. No additional authorization fields on grant mappings, attribute bag, expression language, or automatic grant-predicate injection are part of v1.

**Record access does not imply field access.** Use explicit application-owned read projections and writable-field allowlists. Excluding a field from the response is not enough if callers can infer it through filtering, sorting, search, aggregates, counts or related objects. Enforce field rules on those surfaces too. Validate writes against a dedicated input shape; do not silently apply unauthorized fields or mass-assign request data to entities.

**Request assurance is a separate gate.** Evaluate required proof level or freshness from verified request context. Missing or insufficient required assurance denies; passing this gate never substitutes for a grant.

**Guard the write itself.** Bind the exact target and validated proposed state, including destination and changed fields where relevant. Enforce the grant and state predicates in a guarded statement or a transaction with concurrency controls that prevent the checked facts from changing before the write. A prior `@Has` pass alone is not sufficient. For creates and moves, authorize the proposed state explicitly rather than inheriting permission from a parent or the old context by default. Fail closed if policy inputs or enforcement cannot be bound.

## Quarkus integration and verification

Adding the dependency lets Quarkus discover the Jakarta REST provider and CDI interceptor from the library's bean archive. No manual provider registration is needed; do not replace discovery with an `Application` allowlist. The request filter runs before the endpoint method, resolves the Quarkus identity, and suspends the REST request asynchronously while dispatching synchronous JPA admission to a Vert.x worker, off the event loop. The interceptor checks the grant decision and bound argument before invoking the method. Host code must not rely on that gate for business I/O in constructors, resource locators, pre-match filters or custom parameter converters.

Run `mvn clean verify` from the repository root with JDK 21 and Maven 3.9. The single module builds `target/nabu-authz-1.0-SNAPSHOT.jar`; the test application and H2 are test-only. `mvn -B -o clean verify` passed **15 tests** with Java 21, Maven 3.9.12 and Quarkus 3.39.5. The in-module Quarkus test applications use isolated in-memory H2 databases with Dev Services disabled:

| Evidence | Verified behavior |
| --- | --- |
| Eleven [startup rejection tests](src/test/java/be/nabu/authz/fixture/InvalidBindingTest.java) | Unknown grant shape, ambiguous grant shape, unmapped entity, incompatible mapped attribute, `@ContextId` on a global binding, inherited interface declarations (including a generic interface), superclass methods with and without overrides, competing declarations, and duplicate bound path-template names. The harness emitted an ArC indexing warning about its outer JUnit class; each test asserted the expected startup error. |
| Four HTTP tests ([proactive](src/test/java/be/nabu/authz/fixture/AdmissionTest.java) and [lazy](src/test/java/be/nabu/authz/fixture/LazyAdmissionTest.java)) | Quarkus discovered the authorization provider and interceptor from the test application archive without manual registration. Tests sent HTTP requests over random loopback ports and covered proactive and lazy authentication, an event-loop endpoint with blocking JPA admission, exact/any-record/global/guest scopes, invalid or retargeted context arguments, `401`/`403`/`500`, and application-authored `EXISTS` paging and counts with duplicate grant paths and empty results. |

### Host verification still required

The in-module tests do not verify a separately packaged host consuming the library JAR. They use a test-only authentication mechanism and test credentials, not the Nabu authentication bridge or an external identity provider. Verify the deployed identity mechanism's UUID mapping (including a custom resolver if used), credential rejection and challenge behavior, and infrastructure failures. Verify the chosen database schema and relation semantics, deployment routing and security policies in the target environment. The tests do not exercise subresource locator routes or a custom identity resolver. PostgreSQL, native images and browser routing were not exercised by these suites. Test host-owned field rules, assurance and concurrency-safe writes in the application; the library does not implement them. For development upgrades, migrate the host-owned grant relations yourself; there is no library database migration.

## Optional proposal: decision audit

Authorization audit records who attempted which action, its scope or target, the result and a bounded reason. If adopted, correlate to the request or job, minimize sensitive data, and define retention and access controls. Audit is distinct from business history (what actually changed, recorded with the committed change) and grant provenance (why a grant exists, such as membership or delegation). The base relations do not expose provenance, and v1 does not require persistent decision audit.

## Legacy precedent and alternatives

The old Node central admin is an optional precedent for managing grants or roles, not a required UI, service, or platform data model. Endpoint roles can cover coarse admission but not record selection. Database row-level security can add defense in depth but requires deliberate identity propagation and applies implicitly to queries; it is not the v1 default. External policy engines can centralize policy, but point decisions alone do not provide database-scoped lists and counts. None of these alternatives is required by the agreed design.

## Licensing

The Nabu source distribution includes the [GNU Lesser General Public License, version 3](https://www.gnu.org/licenses/lgpl-3.0.html), and the accompanying GPLv3 text. This checkout does not yet include standalone copies of those license files; include both texts when preparing the separate distribution.

Quarkus and the Jakarta APIs used here are open source; Quarkus is Apache-2.0, Hibernate ORM 7 uses Apache-2.0, and H2 is dual-licensed MPL-2.0/EPL-1.0. No paid provider is required.
