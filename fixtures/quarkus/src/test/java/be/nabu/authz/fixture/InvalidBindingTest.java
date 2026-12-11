package be.nabu.authz.fixture;

import java.util.UUID;

import be.nabu.authz.api.ContextId;
import be.nabu.authz.api.GlobalGrant;
import be.nabu.authz.api.Grant;
import be.nabu.authz.api.Has;
import be.nabu.authz.api.RecordGrant;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.QueryParam;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

class InvalidBindingTest {
	private static QuarkusExtensionTest rejects(Class<?> endpoint, Class<?> model, String diagnosis, Class<?>... declarations) {
		return new QuarkusExtensionTest().withApplicationRoot(jar -> jar.addClasses(endpoint, UnknownGrant.class, UnmappedGrant.class)
			.addClass(model).addClasses(declarations)
			.addAsResource("application.properties"))
			.overrideConfigKey("quarkus.datasource.jdbc.url", "jdbc:h2:mem:authz_invalid")
			.overrideConfigKey("quarkus.devservices.enabled", "false")
			.overrideConfigKey("quarkus.http.test-port", "0")
			.assertException(failure -> {
				Throwable cause = failure;
				while (cause != null && !String.valueOf(cause.getMessage()).contains(diagnosis)) {
					cause = cause.getCause();
				}
				if (cause == null) {
					throw new AssertionError("Expected: " + diagnosis, failure);
				}
			});
	}

	@Nested
	class UnknownShape {
		@RegisterExtension
		static final QuarkusExtensionTest HOST = rejects(UnknownEndpoint.class, UnknownGrant.class, "exactly one grant shape");

		@Test
		void refusesStartup() {
			throw new AssertionError("Unexpected startup");
		}
	}

	@Nested
	class AmbiguousShape {
		@RegisterExtension
		static final QuarkusExtensionTest HOST = rejects(AmbiguousEndpoint.class, AmbiguousGrant.class, "exactly one grant shape");

		@Test
		void refusesStartup() {
			throw new AssertionError("Unexpected startup");
		}
	}

	@Nested
	class MissingMapping {
		@RegisterExtension
		static final QuarkusExtensionTest HOST = rejects(UnmappedEndpoint.class, UnmappedGrant.class, "Grant entity is not mapped");

		@Test
		void refusesStartup() {
			throw new AssertionError("Unexpected startup");
		}
	}

	@Nested
	class WrongMapping {
		@RegisterExtension
		static final QuarkusExtensionTest HOST = rejects(MismappedEndpoint.class, MismappedGrant.class, ".subjectId: expected basic UUID");

		@Test
		void refusesStartup() {
			throw new AssertionError("Unexpected startup");
		}
	}

	@Nested
	class GlobalContext {
		@RegisterExtension
		static final QuarkusExtensionTest HOST = rejects(GlobalContextEndpoint.class, UnmappedGrant.class, "global grants do not take a context");

		@Test
		void refusesStartup() {
			throw new AssertionError("Unexpected startup");
		}
	}

	@Nested
	class InterfaceDeclaration {
		@RegisterExtension
		static final QuarkusExtensionTest HOST = rejects(InterfaceEndpoint.class, UnmappedGrant.class,
			"inherited or ambiguous @Has/@ContextId declaration", RouteContract.class);

		@Test
		void refusesStartup() {
			throw new AssertionError("Unexpected startup");
		}
	}

	@Nested
	class SuperclassOverride {
		@RegisterExtension
		static final QuarkusExtensionTest HOST = rejects(OverrideEndpoint.class, UnmappedGrant.class,
			"inherited or ambiguous @Has/@ContextId declaration", BaseEndpoint.class);

		@Test
		void refusesStartup() {
			throw new AssertionError("Unexpected startup");
		}
	}

	@Nested
	class InheritedSuperclassMethod {
		@RegisterExtension
		static final QuarkusExtensionTest HOST = rejects(InheritedEndpoint.class, UnmappedGrant.class,
			"inherited or ambiguous @Has/@ContextId declaration", BaseEndpoint.class);

		@Test
		void refusesStartup() {
			throw new AssertionError("Unexpected startup");
		}
	}

	@Nested
	class GenericInterfaceDeclaration {
		@RegisterExtension
		static final QuarkusExtensionTest HOST = rejects(GenericEndpoint.class, UnmappedGrant.class,
			"inherited or ambiguous @Has/@ContextId declaration", GenericContract.class);

		@Test
		void refusesStartup() {
			throw new AssertionError("Unexpected startup");
		}
	}

	@Nested
	class ConflictingDeclarations {
		@RegisterExtension
		static final QuarkusExtensionTest HOST = rejects(ConflictingEndpoint.class, UnmappedGrant.class,
			"inherited or ambiguous @Has/@ContextId declaration", RouteContract.class, OtherContract.class);

		@Test
		void refusesStartup() {
			throw new AssertionError("Unexpected startup");
		}
	}

	@Nested
	class DuplicatePathName {
		@RegisterExtension
		static final QuarkusExtensionTest HOST = rejects(DuplicatePathEndpoint.class, UnmappedRecordGrant.class,
			"duplicate @ContextId path-template name: id");

		@Test
		void refusesStartup() {
			throw new AssertionError("Unexpected startup");
		}
	}

	public interface RouteContract {
		@GET
		@Has(permission = "read", grant = UnmappedGrant.class)
		String get();
	}

	public interface OtherContract {
		@GET
		@Has(permission = "other", grant = UnmappedGrant.class)
		String get();
	}

	@Path("/bad")
	public static class InterfaceEndpoint implements RouteContract {
		@Override
		public String get() {
			throw new AssertionError("Unexpected endpoint invocation");
		}
	}

	public static class BaseEndpoint {
		@GET
		@Has(permission = "read", grant = UnmappedGrant.class)
		public String get() {
			throw new AssertionError("Unexpected endpoint invocation");
		}
	}

	@Path("/bad")
	public static class OverrideEndpoint extends BaseEndpoint {
		@Override
		public String get() {
			throw new AssertionError("Unexpected endpoint invocation");
		}
	}

	@Path("/bad")
	public static class InheritedEndpoint extends BaseEndpoint {
	}

	public interface GenericContract<T> {
		@GET
		@Has(permission = "read", grant = UnmappedGrant.class)
		String get(@QueryParam("value") T value);
	}

	@Path("/bad")
	public static class GenericEndpoint implements GenericContract<String> {
		@Override
		public String get(String value) {
			throw new AssertionError("Unexpected endpoint invocation");
		}
	}

	@Path("/bad")
	public static class ConflictingEndpoint implements RouteContract, OtherContract {
		@Override
		@GET
		@Has(permission = "local", grant = UnmappedGrant.class)
		public String get() {
			throw new AssertionError("Unexpected endpoint invocation");
		}
	}

	@Path("/bad/{id}")
	public static class DuplicatePathEndpoint {
		@GET
		@Path("/record/{id: [0-9a-f-]+}")
		@Has(permission = "read", grant = UnmappedRecordGrant.class)
		public String get(@ContextId @PathParam("id") String id) {
			throw new AssertionError("Unexpected endpoint invocation");
		}
	}

	@Path("/bad")
	public static class UnknownEndpoint {
		@GET
		@Has(permission = "read", grant = UnknownGrant.class)
		public String get() {
			throw new AssertionError("Unexpected endpoint invocation");
		}
	}

	@Path("/bad")
	public static class AmbiguousEndpoint {
		@GET
		@Has(permission = "read", grant = AmbiguousGrant.class)
		public String get() {
			throw new AssertionError("Unexpected endpoint invocation");
		}
	}

	@Path("/bad")
	public static class UnmappedEndpoint {
		@GET
		@Has(permission = "read", grant = UnmappedGrant.class)
		public String get() {
			throw new AssertionError("Unexpected endpoint invocation");
		}
	}

	@Path("/bad")
	public static class MismappedEndpoint {
		@GET
		@Has(permission = "read", grant = MismappedGrant.class)
		public String get() {
			throw new AssertionError("Unexpected endpoint invocation");
		}
	}

	@Path("/bad")
	public static class GlobalContextEndpoint {
		@GET
		@Has(permission = "read", grant = UnmappedGrant.class)
		public String get(@ContextId @QueryParam("id") String id) {
			throw new AssertionError("Unexpected endpoint invocation");
		}
	}

	public static class UnknownGrant implements Grant {
		@Override
		public String getPermission() {
			return "read";
		}
	}

	public static class AmbiguousGrant extends UnmappedGrant implements RecordGrant {
		@Override
		public UUID getContextId() {
			return new UUID(0, 11);
		}
	}

	public static class UnmappedRecordGrant extends UnknownGrant implements RecordGrant {
		@Override
		public UUID getContextId() {
			return new UUID(0, 11);
		}

		@Override
		public UUID getSubjectId() {
			return new UUID(0, 1);
		}
	}

	public static class UnmappedGrant extends UnknownGrant implements GlobalGrant {
		@Override
		public UUID getSubjectId() {
			return new UUID(0, 1);
		}
	}
}

@Entity
@Table(name = "mismapped_grants")
class MismappedGrant implements GlobalGrant {
	@Id
	private UUID id;
	private String subjectId;
	private String permission;

	@Override
	@Transient
	public UUID getSubjectId() {
		return UUID.fromString(subjectId);
	}

	@Override
	public String getPermission() {
		return permission;
	}
}
