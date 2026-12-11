package be.nabu.authz.fixture;

import java.util.UUID;

import be.nabu.authz.fixture.persistence.ApplicationGrant;
import be.nabu.authz.fixture.persistence.Location;
import be.nabu.authz.fixture.persistence.LocationGrant;
import be.nabu.authz.fixture.persistence.LocationGuestGrant;
import io.quarkus.runtime.StartupEvent;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import jakarta.transaction.Transactional;

@ApplicationScoped
public class Seed {
	public static final UUID ALICE = id(1);
	public static final UUID BOB = id(2);
	public static final UUID FIRST = id(11);
	public static final UUID SECOND = id(12);
	public static final UUID THIRD = id(13);
	public static final UUID FOURTH = id(14);
	public static final String READ = "location.read";

	@Inject
	private EntityManager em;

	@Transactional
	void seed(@Observes StartupEvent event) {
		em.persist(new Location(FIRST, "Same", "Brussels"));
		em.persist(new Location(SECOND, "Same", "Brussels"));
		em.persist(new Location(THIRD, "Other", "Ghent"));
		em.persist(new Location(FOURTH, "Private", "Brussels"));
		em.persist(new LocationGrant(FIRST, ALICE, READ));
		em.persist(new LocationGrant(FIRST, ALICE, READ));
		em.persist(new LocationGrant(SECOND, ALICE, READ));
		em.persist(new LocationGrant(THIRD, ALICE, READ));
		em.persist(new LocationGrant(FOURTH, ALICE, "location.update"));
		em.persist(new LocationGrant(FOURTH, BOB, "location.update"));
		em.persist(new LocationGuestGrant(FOURTH, READ));
		em.persist(new ApplicationGrant(ALICE, "system.read"));
	}

	private static UUID id(long suffix) {
		return new UUID(0, suffix);
	}
}
