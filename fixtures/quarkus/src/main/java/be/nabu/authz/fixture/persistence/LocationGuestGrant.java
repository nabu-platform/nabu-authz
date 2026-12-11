package be.nabu.authz.fixture.persistence;

import java.util.UUID;

import be.nabu.authz.api.GuestRecordGrant;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "grant_guest_locations")
public class LocationGuestGrant implements GuestRecordGrant {
	@Id
	private UUID id;
	@Column(name = "context_id", nullable = false)
	private UUID contextId;
	@Column(nullable = false)
	private String permission;

	protected LocationGuestGrant() {
	}

	public LocationGuestGrant(UUID contextId, String permission) {
		this.id = UUID.randomUUID();
		this.contextId = contextId;
		this.permission = permission;
	}

	@Override
	public UUID getContextId() {
		return contextId;
	}

	@Override
	public String getPermission() {
		return permission;
	}
}
