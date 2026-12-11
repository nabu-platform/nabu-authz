package be.nabu.authz.api;

import java.util.UUID;

public interface GuestRecordGrant extends Grant {
	UUID getContextId();
}
