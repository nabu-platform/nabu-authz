package be.nabu.authz.fixture.persistence;

import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "locations")
public class Location {
	@Id
	private UUID id;
	@Column(nullable = false)
	private String name;
	@Column(nullable = false)
	private String city;

	protected Location() {
	}

	public Location(UUID id, String name, String city) {
		this.id = id;
		this.name = name;
		this.city = city;
	}
}
