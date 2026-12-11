package be.nabu.authz.fixture;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.UUID;
import java.util.function.Consumer;

import org.jboss.shrinkwrap.api.spec.JavaArchive;

import io.quarkus.test.QuarkusExtensionTest;

final class TestApplication {
	private static final HttpClient CLIENT = HttpClient.newHttpClient();

	private TestApplication() {
	}

	static QuarkusExtensionTest admission(boolean proactive) {
		return withArchive(jar -> jar.addClasses(TestApplication.class, Seed.class)
			.addPackages(true, "be.nabu.authz.fixture.persistence", "be.nabu.authz.fixture.rest"))
			.overrideConfigKey("quarkus.http.auth.proactive", Boolean.toString(proactive));
	}

	static void check(URI locations, int status, String route, String credential, String body) throws Exception {
		var request = HttpRequest.newBuilder(locations.resolve(route)).timeout(Duration.ofSeconds(10));
		if (credential != null) {
			request.header("Authorization", "Fixture " + credential);
		}
		var result = CLIENT.send(request.build(), HttpResponse.BodyHandlers.ofString());
		assertEquals(status, result.statusCode(), () -> route + ": " + result.body());
		if (body != null) {
			assertEquals(body, result.body());
		}
	}

	static QuarkusExtensionTest withArchive(Consumer<JavaArchive> configure) {
		return new QuarkusExtensionTest().withApplicationRoot(jar -> {
			jar.addPackages(true, "be.nabu.authz.api", "be.nabu.authz.rest")
				.addAsManifestResource("META-INF/beans.xml", "beans.xml")
				.addAsResource("application.properties");
			configure.accept(jar);
		}).overrideConfigKey("quarkus.datasource.jdbc.url", "jdbc:h2:mem:authz_" + UUID.randomUUID());
	}
}
