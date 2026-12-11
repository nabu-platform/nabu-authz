package be.nabu.authz.api;

import java.util.UUID;

public interface GlobalGrant extends Grant {
	UUID getSubjectId();
}
