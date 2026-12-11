package be.nabu.authz.fixture;

import static be.nabu.authz.fixture.TestApplication.check;

import java.net.URI;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

import io.quarkus.test.QuarkusExtensionTest;
import io.quarkus.test.common.http.TestHTTPResource;

class AdmissionTest {
	@RegisterExtension
	static final QuarkusExtensionTest HOST = TestApplication.admission(true);

	@TestHTTPResource("/api/locations/")
	private URI locations;

	@Test
	void exactContextNeverWidens() throws Exception {
		check(locations, 200, "exact/" + Seed.FIRST, "alice", "[" + Seed.FIRST + "]");
		check(locations, 403, "exact/" + Seed.FOURTH, "alice", null);
		check(locations, 403, "exact/" + Seed.FIRST, "bob", null);
		check(locations, 403, "exact/1-0-0-0-b", "alice", null);
		check(locations, 403, "exact/not-a-uuid", "alice", null);
		check(locations, 403, "query", "alice", null);
		check(locations, 403, "query?id=", "alice", null);
		check(locations, 403, "query?id=" + Seed.FIRST + "&id=" + Seed.FOURTH, "alice", null);
		check(locations, 200, "query?id=" + Seed.FIRST, "alice", Seed.FIRST.toString());
		check(locations, 200, "query?id=%30" + Seed.FIRST.toString().substring(1), "alice", Seed.FIRST.toString());
		check(locations, 403, "converted?converted=" + Seed.FIRST, "alice", null);
	}

	@Test
	void identitiesAndScopesDoNotFallBack() throws Exception {
		for (String credential : new String[] {null, "expired", "rejected"}) {
			check(locations, 401, "exact/" + Seed.FIRST, credential, null);
			check(locations, 401, "global", credential, null);
			check(locations, 200, "guest/" + Seed.FOURTH, credential, Seed.FOURTH.toString());
		}
		check(locations, 200, "guest-any", null, "guest");
		check(locations, 403, "guest/" + Seed.FIRST, null, null);
		check(locations, 403, "guest/not-a-uuid", null, null);
		check(locations, 403, "guest/" + Seed.FOURTH, "alice", null);
		check(locations, 401, "guest/" + Seed.FOURTH, "external", null);
		check(locations, 500, "guest/" + Seed.FOURTH, "unavailable", null);
		check(locations, 200, "global", "alice", "event-loop");
		check(locations, 403, "global", "bob", null);
	}

	@Test
	void listsAndCountsAreAppScoped() throws Exception {
		check(locations, 200, "page?city=Brussels&offset=0", "alice", "[" + Seed.FIRST + "]/2");
		check(locations, 200, "gated?city=Brussels&offset=1", "alice", "[" + Seed.SECOND + "]/2");
		check(locations, 200, "gated?city=Antwerp", "alice", "[]/0");
		check(locations, 200, "page?city=Brussels", "bob", "[]/0");
		check(locations, 403, "gated?city=Brussels", "bob", null);
		check(locations, 401, "page?city=Brussels", null, null);
	}
}
