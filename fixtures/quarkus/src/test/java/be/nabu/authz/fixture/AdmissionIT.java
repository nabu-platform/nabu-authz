package be.nabu.authz.fixture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class AdmissionIT {
	private static final Pattern LISTENING = Pattern.compile("Listening on: (http://127\\.0\\.0\\.1:\\d+)");
	private static final HttpClient CLIENT = HttpClient.newHttpClient();
	private static Host proactive;

	@BeforeAll
	static void launch() throws Exception {
		proactive = new Host();
		proactive.ready.get(45, TimeUnit.SECONDS);
	}

	@AfterAll
	static void stop() throws Exception {
		if (proactive != null) {
			proactive.close();
		}
	}

	@Test
	void exactContextNeverWidens() throws Exception {
		check(proactive, 200, "exact/" + Seed.FIRST, "alice", "[" + Seed.FIRST + "]");
		check(proactive, 403, "exact/" + Seed.FOURTH, "alice", null);
		check(proactive, 403, "exact/" + Seed.FIRST, "bob", null);
		check(proactive, 403, "exact/1-0-0-0-b", "alice", null);
		check(proactive, 403, "exact/not-a-uuid", "alice", null);
		check(proactive, 403, "query", "alice", null);
		check(proactive, 403, "query?id=", "alice", null);
		check(proactive, 403, "query?id=" + Seed.FIRST + "&id=" + Seed.FOURTH, "alice", null);
		check(proactive, 200, "query?id=" + Seed.FIRST, "alice", Seed.FIRST.toString());
		check(proactive, 200, "query?id=%30" + Seed.FIRST.toString().substring(1), "alice", Seed.FIRST.toString());
		check(proactive, 403, "converted?converted=" + Seed.FIRST, "alice", null);
	}

	@Test
	void identitiesAndScopesDoNotFallBack() throws Exception {
		for (String credential : new String[] {null, "expired", "rejected"}) {
			check(proactive, 401, "exact/" + Seed.FIRST, credential, null);
			check(proactive, 401, "global", credential, null);
			check(proactive, 200, "guest/" + Seed.FOURTH, credential, Seed.FOURTH.toString());
		}
		check(proactive, 200, "guest-any", null, "guest");
		check(proactive, 403, "guest/" + Seed.FIRST, null, null);
		check(proactive, 403, "guest/not-a-uuid", null, null);
		check(proactive, 403, "guest/" + Seed.FOURTH, "alice", null);
		check(proactive, 401, "guest/" + Seed.FOURTH, "external", null);
		check(proactive, 500, "guest/" + Seed.FOURTH, "unavailable", null);
		check(proactive, 200, "global", "alice", "event-loop");
		check(proactive, 403, "global", "bob", null);
	}

	@Test
	void listsAndCountsAreAppScoped() throws Exception {
		check(proactive, 200, "page?city=Brussels&offset=0", "alice", "[" + Seed.FIRST + "]/2");
		check(proactive, 200, "gated?city=Brussels&offset=1", "alice", "[" + Seed.SECOND + "]/2");
		check(proactive, 200, "gated?city=Antwerp", "alice", "[]/0");
		check(proactive, 200, "page?city=Brussels", "bob", "[]/0");
		check(proactive, 403, "gated?city=Brussels", "bob", null);
		check(proactive, 401, "page?city=Brussels", null, null);
	}

	@Test
	void lazyAuthenticationIsResolvedBeforeAdmission() throws Exception {
		try (Host lazy = new Host("-Dquarkus.http.auth.proactive=false")) {
			check(lazy, 200, "global", "alice", "event-loop");
			check(lazy, 403, "guest/" + Seed.FOURTH, "alice", null);
			check(lazy, 200, "guest/" + Seed.FOURTH, "rejected", Seed.FOURTH.toString());
			check(lazy, 500, "guest/" + Seed.FOURTH, "unavailable", null);
		}
	}

	private static void check(Host host, int status, String route, String credential, String body) throws Exception {
		var request = HttpRequest.newBuilder(URI.create(host.ready.get(45, TimeUnit.SECONDS) + "/api/locations/" + route))
			.timeout(Duration.ofSeconds(10));
		if (credential != null) {
			request.header("Authorization", "Fixture " + credential);
		}
		var result = CLIENT.send(request.build(), HttpResponse.BodyHandlers.ofString());
		assertEquals(status, result.statusCode(), () -> route + ": " + result.body() + "\n" + host.output);
		if (body != null) {
			assertEquals(body, result.body());
		}
	}

	private static final class Host implements AutoCloseable {
		private final Process process;
		private final Thread outputReader;
		private final CompletableFuture<String> ready = new CompletableFuture<>();
		private final StringBuffer output = new StringBuffer();

		Host(String... options) throws Exception {
			var command = new ArrayList<>(List.of(Path.of(System.getProperty("java.home"), "bin", "java").toString()));
			command.addAll(List.of(options));
			command.addAll(List.of("-Dquarkus.http.host=127.0.0.1", "-Dquarkus.http.port=0",
				"-Dquarkus.devservices.enabled=false", "-Dquarkus.datasource.jdbc.url=jdbc:h2:mem:authz_fixture",
				"-Dquarkus.console.color=false", "-jar", "target/quarkus-app/quarkus-run.jar"));
			var builder = new ProcessBuilder(command).redirectErrorStream(true);
			builder.environment().clear();
			process = builder.start();
			outputReader = Thread.startVirtualThread(() -> {
				try (var reader = process.inputReader()) {
					for (String line; (line = reader.readLine()) != null;) {
						output.append(line).append('\n');
						var match = LISTENING.matcher(line);
						if (match.find()) {
							ready.complete(match.group(1));
						}
					}
					ready.completeExceptionally(new IllegalStateException(output.toString()));
				}
				catch (Exception e) {
					System.getLogger(AdmissionIT.class.getName()).log(System.Logger.Level.ERROR, "Cannot read fixture output", e);
					ready.completeExceptionally(e);
				}
			});
		}

		@Override
		public void close() throws Exception {
			if (process.isAlive()) {
				ProcessHandle.of(process.pid()).orElseThrow().destroy();
			}
			if (!process.waitFor(10, TimeUnit.SECONDS)) {
				process.destroyForcibly();
				assertTrue(process.waitFor(10, TimeUnit.SECONDS), "Fixture did not stop");
			}
			outputReader.join();
		}
	}
}
