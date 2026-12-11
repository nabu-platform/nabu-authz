package be.nabu.authz.fixture.rest;

import java.util.Set;

import be.nabu.authz.fixture.Seed;
import io.quarkus.security.identity.IdentityProviderManager;
import io.quarkus.security.identity.SecurityIdentity;
import io.quarkus.security.identity.request.AuthenticationRequest;
import io.quarkus.security.runtime.QuarkusPrincipal;
import io.quarkus.security.runtime.QuarkusSecurityIdentity;
import io.quarkus.vertx.http.runtime.security.ChallengeData;
import io.quarkus.vertx.http.runtime.security.HttpAuthenticationMechanism;
import io.smallrye.mutiny.Uni;
import io.vertx.ext.web.RoutingContext;
import jakarta.inject.Singleton;
import jakarta.ws.rs.core.HttpHeaders;

@Singleton
public class FixtureAuthentication implements HttpAuthenticationMechanism {
	@Override
	public Uni<SecurityIdentity> authenticate(RoutingContext request, IdentityProviderManager providers) {
		String authorization = request.request().getHeader(HttpHeaders.AUTHORIZATION);
		if ("Fixture unavailable".equals(authorization)) {
			return Uni.createFrom().failure(new IllegalStateException("Fixture verification infrastructure unavailable"));
		}
		String principal = switch (authorization == null ? "" : authorization) {
			case "Fixture alice" -> Seed.ALICE.toString();
			case "Fixture bob" -> Seed.BOB.toString();
			case "Fixture external" -> "unmapped-external-principal";
			default -> null; // Missing, expired and rejected credentials produce no verified identity.
		};
		return Uni.createFrom().item(principal == null ? null : QuarkusSecurityIdentity.builder()
			.setPrincipal(new QuarkusPrincipal(principal)).build());
	}

	@Override
	public Uni<ChallengeData> getChallenge(RoutingContext request) {
		return Uni.createFrom().item(new ChallengeData(401, HttpHeaders.WWW_AUTHENTICATE, "Fixture"));
	}

	@Override
	public Set<Class<? extends AuthenticationRequest>> getCredentialTypes() {
		return Set.of();
	}
}
