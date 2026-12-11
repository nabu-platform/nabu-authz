package be.nabu.authz.rest;

import java.lang.reflect.Modifier;
import java.util.UUID;

import be.nabu.authz.api.GlobalGrant;
import be.nabu.authz.api.Grant;
import be.nabu.authz.api.GuestRecordGrant;
import be.nabu.authz.api.RecordGrant;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import jakarta.persistence.metamodel.Attribute;
import jakarta.persistence.metamodel.EntityType;

@ApplicationScoped
class GrantAdmission {
	private final EntityManager em;

	@Inject
	GrantAdmission(EntityManager em) {
		this.em = em;
	}

	enum Scope {
		RECORD, GLOBAL, GUEST;

		static Scope of(Class<? extends Grant> type) {
			boolean record = RecordGrant.class.isAssignableFrom(type);
			boolean global = GlobalGrant.class.isAssignableFrom(type);
			boolean guest = GuestRecordGrant.class.isAssignableFrom(type);
			if (Modifier.isAbstract(type.getModifiers()) || (record ? 1 : 0) + (global ? 1 : 0) + (guest ? 1 : 0) != 1) {
				throw new IllegalStateException("Expected a concrete entity with exactly one grant shape: " + type.getName());
			}
			return record ? RECORD : global ? GLOBAL : GUEST;
		}
	}

	void validate(Class<? extends Grant> type, Scope scope) {
		var entity = em.getMetamodel().getEntities().stream().filter(e -> e.getJavaType() == type).findFirst()
			.orElseThrow(() -> new IllegalStateException("Grant entity is not mapped in the default persistence unit: " + type.getName()));
		validateAttribute(entity, "permission", String.class, true);
		validateAttribute(entity, "subjectId", UUID.class, scope != Scope.GUEST);
		validateAttribute(entity, "contextId", UUID.class, scope != Scope.GLOBAL);
	}

	private static void validateAttribute(EntityType<?> entity, String name, Class<?> type, boolean required) {
		var attribute = entity.getAttributes().stream().filter(a -> a.getName().equals(name)).findFirst();
		if (required ? attribute.isEmpty() || attribute.get().getJavaType() != type
				|| attribute.get().getPersistentAttributeType() != Attribute.PersistentAttributeType.BASIC : attribute.isPresent()) {
			throw new IllegalStateException("Invalid grant mapping " + entity.getJavaType().getName() + "." + name
				+ (required ? ": expected basic " + type.getSimpleName() : ": not part of this grant shape"));
		}
	}

	boolean allows(Class<? extends Grant> type, Scope scope, String permission, UUID subject, UUID context) {
		var cb = em.getCriteriaBuilder();
		var criteria = cb.createQuery(Integer.class);
		var row = criteria.from(type);
		var matches = cb.and(cb.equal(row.type(), type), cb.equal(row.get("permission"), permission));
		if (scope != Scope.GUEST) {
			matches = cb.and(matches, cb.equal(row.get("subjectId"), subject));
		}
		if (scope != Scope.GLOBAL) {
			matches = cb.and(matches, context == null ? cb.isNotNull(row.get("contextId")) : cb.equal(row.get("contextId"), context));
		}
		return !em.createQuery(criteria.select(cb.literal(1)).where(matches)).setMaxResults(1).getResultList().isEmpty();
	}
}
