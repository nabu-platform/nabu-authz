package be.nabu.authz.api;

import java.util.UUID;

public interface RecordGrant extends Grant {
	UUID getContextId();
	UUID getSubjectId();
}
