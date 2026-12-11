package be.nabu.authz.fixture;

import static be.nabu.authz.fixture.TestApplication.check;

import java.net.URI;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

import io.quarkus.test.QuarkusExtensionTest;
import io.quarkus.test.common.http.TestHTTPResource;

class LazyAdmissionTest {
	@RegisterExtension
	static final QuarkusExtensionTest HOST = TestApplication.admission(false);

	@TestHTTPResource("/api/locations/")
	private URI locations;

	@Test
	void lazyAuthenticationIsResolvedBeforeAdmission() throws Exception {
		check(locations, 200, "global", "alice", "event-loop");
		check(locations, 403, "guest/" + Seed.FOURTH, "alice", null);
		check(locations, 200, "guest/" + Seed.FOURTH, "rejected", Seed.FOURTH.toString());
		check(locations, 500, "guest/" + Seed.FOURTH, "unavailable", null);
	}
}
