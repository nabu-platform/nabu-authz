package be.nabu.authz.fixture.persistence;

import java.util.UUID;

import be.nabu.authz.api.RecordGrant;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "grant_locations")
public class LocationGrant implements RecordGrant {
	@Id
	private UUID id;
	@Column(name = "context_id", nullable = false)
	private UUID contextId;
	@Column(name = "subject_id", nullable = false)
	private UUID subjectId;
	@Column(nullable = false)
	private String permission;

	protected LocationGrant() {
	}

	public LocationGrant(UUID contextId, UUID subjectId, String permission) {
		this.id = UUID.randomUUID();
		this.contextId = contextId;
		this.subjectId = subjectId;
		this.permission = permission;
	}

	@Override
	public UUID getContextId() {
		return contextId;
	}

	@Override
	public UUID getSubjectId() {
		return subjectId;
	}

	@Override
	public String getPermission() {
		return permission;
	}
}
