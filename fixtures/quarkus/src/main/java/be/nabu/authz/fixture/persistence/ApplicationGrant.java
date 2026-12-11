package be.nabu.authz.fixture.persistence;

import java.util.UUID;

import be.nabu.authz.api.GlobalGrant;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "grant_global")
public class ApplicationGrant implements GlobalGrant {
	@Id
	private UUID id;
	@Column(name = "subject_id", nullable = false)
	private UUID subjectId;
	@Column(nullable = false)
	private String permission;

	protected ApplicationGrant() {
	}

	public ApplicationGrant(UUID subjectId, String permission) {
		this.id = UUID.randomUUID();
		this.subjectId = subjectId;
		this.permission = permission;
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
