package be.nabu.authz.rest;

import java.util.UUID;
import java.util.regex.Pattern;

import be.nabu.authz.api.SubjectIdResolver;
import io.quarkus.runtime.StartupEvent;
import io.quarkus.security.UnauthorizedException;
import io.quarkus.security.identity.SecurityIdentity;
import jakarta.enterprise.context.RequestScoped;
import jakarta.enterprise.event.Observes;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;

@RequestScoped
public class VerifiedSubject {
	private static final Pattern UUID_TEXT = Pattern.compile("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}");
	private final SecurityIdentity current;
	private final Instance<SubjectIdResolver> resolver;
	private boolean resolved;
	private UUID subjectId;

	@Inject
	public VerifiedSubject(SecurityIdentity current, Instance<SubjectIdResolver> resolver) {
		this.current = current;
		this.resolver = resolver;
	}

	/** For blocking resources: null means anonymous, not an unmappable authenticated identity. */
	public UUID id() {
		return resolved ? subjectId : id(current);
	}

	UUID id(SecurityIdentity identity) {
		if (identity == null || identity.isAnonymous()) {
			subjectId = null;
			resolved = true;
			return null;
		}
		var principal = identity.getPrincipal();
		UUID id = resolver.isUnsatisfied()
			? parse(principal == null ? null : principal.getName())
			: resolver.get().resolve(identity);
		if (id == null) {
			throw new UnauthorizedException();
		}
		subjectId = id;
		resolved = true;
		return id;
	}

	void validate(@Observes StartupEvent event) {
		if (resolver.isAmbiguous()) {
			throw new IllegalStateException("nabu-authz requires at most one SubjectIdResolver");
		}
	}

	static UUID parse(String text) {
		return text != null && UUID_TEXT.matcher(text).matches() ? UUID.fromString(text) : null;
	}
}
