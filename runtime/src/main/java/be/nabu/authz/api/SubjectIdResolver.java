package be.nabu.authz.api;

import java.util.UUID;

import io.quarkus.security.identity.SecurityIdentity;

/** Maps a non-anonymous, authenticated Quarkus identity to its stable local subject ID. */
public interface SubjectIdResolver {
	UUID resolve(SecurityIdentity identity);
}
