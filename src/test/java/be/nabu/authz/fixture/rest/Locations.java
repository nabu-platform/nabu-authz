package be.nabu.authz.fixture.rest;

import java.util.UUID;

import be.nabu.authz.api.ContextId;
import be.nabu.authz.api.Has;
import be.nabu.authz.fixture.Seed;
import be.nabu.authz.fixture.persistence.ApplicationGrant;
import be.nabu.authz.fixture.persistence.LocationGrant;
import be.nabu.authz.fixture.persistence.LocationGuestGrant;
import be.nabu.authz.rest.VerifiedSubject;
import io.quarkus.security.UnauthorizedException;
import io.smallrye.common.annotation.NonBlocking;
import io.vertx.core.Context;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;

@Path("/api/locations")
@Produces(MediaType.TEXT_PLAIN)
public class Locations {
	private static final String SCOPED = """
		from Location l where l.city = :city and exists (
			select 1 from LocationGrant g where g.contextId = l.id
			and g.subjectId = :subject and g.permission = :permission)
		""";

	@Inject
	private VerifiedSubject subject;
	@Inject
	private EntityManager em;

	@GET
	@Path("/exact/{id}")
	@Has(permission = Seed.READ, grant = LocationGrant.class)
	public String exact(@ContextId @PathParam("id") String id) {
		var rows = em.createQuery("select l.id " + SCOPED + " and l.id = :id", UUID.class)
			.setParameter("city", "Brussels").setParameter("subject", subject.id())
			.setParameter("permission", Seed.READ).setParameter("id", UUID.fromString(id)).getResultList();
		return rows.toString();
	}

	@GET
	@Path("/query")
	@Has(permission = Seed.READ, grant = LocationGrant.class)
	public String query(@ContextId @QueryParam("id") String id) {
		return id;
	}

	@GET
	@Path("/converted")
	@Has(permission = Seed.READ, grant = LocationGrant.class)
	public String converted(@ContextId @QueryParam("converted") String id) {
		return id;
	}

	@GET
	@Path("/global")
	@NonBlocking
	@Has(permission = "system.read", grant = ApplicationGrant.class)
	public String global() {
		return Context.isOnEventLoopThread() ? "event-loop" : "wrong-thread";
	}

	@GET
	@Path("/guest/{id}")
	@Has(permission = Seed.READ, grant = LocationGuestGrant.class)
	public String guest(@ContextId @PathParam("id") String id) {
		return id;
	}

	@GET
	@Path("/guest-any")
	@Has(permission = Seed.READ, grant = LocationGuestGrant.class)
	public String guestAny() {
		return "guest";
	}

	@GET
	@Path("/gated")
	@Has(permission = Seed.READ, grant = LocationGrant.class)
	public String gated(@QueryParam("city") String city, @QueryParam("offset") int offset) {
		return page(city, offset);
	}

	@GET
	@Path("/page")
	public String page(@QueryParam("city") String city, @QueryParam("offset") int offset) {
		UUID id = subject.id();
		if (id == null) {
			throw new UnauthorizedException();
		}
		var rows = em.createQuery("select l.id " + SCOPED + " order by l.name, l.id", UUID.class)
			.setParameter("city", city).setParameter("subject", id).setParameter("permission", Seed.READ)
			.setFirstResult(offset).setMaxResults(1).getResultList();
		var count = em.createQuery("select count(l) " + SCOPED, Long.class)
			.setParameter("city", city).setParameter("subject", id).setParameter("permission", Seed.READ).getSingleResult();
		return rows + "/" + count;
	}
}
