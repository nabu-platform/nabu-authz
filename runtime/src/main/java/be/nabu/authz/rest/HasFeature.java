package be.nabu.authz.rest;

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import be.nabu.authz.api.ContextId;
import be.nabu.authz.api.Grant;
import be.nabu.authz.api.Has;
import be.nabu.authz.rest.GrantAdmission.Scope;
import io.quarkus.runtime.StartupEvent;
import io.quarkus.security.identity.CurrentIdentityAssociation;
import io.quarkus.vertx.VertxContextSupport;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;
import jakarta.ws.rs.Encoded;
import jakarta.ws.rs.HttpMethod;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Priorities;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.container.ContainerRequestFilter;
import jakarta.ws.rs.container.DynamicFeature;
import jakarta.ws.rs.container.ResourceInfo;
import jakarta.ws.rs.core.FeatureContext;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.ext.Provider;
import org.jboss.resteasy.reactive.server.core.ResteasyReactiveRequestContext;
import org.jboss.resteasy.reactive.server.mapping.URITemplate;
import org.jboss.resteasy.reactive.server.spi.ResteasyReactiveContainerRequestContext;

@Provider
@ApplicationScoped
public class HasFeature implements DynamicFeature {
	private final GrantAdmission admission;
	private final CurrentIdentityAssociation identity;
	private final VerifiedSubject subject;
	private final AdmissionReceipt receipt;
	private final Map<Class<? extends Grant>, Scope> mappings = new ConcurrentHashMap<>();
	private volatile boolean started;

	@Inject
	HasFeature(GrantAdmission admission, CurrentIdentityAssociation identity, VerifiedSubject subject, AdmissionReceipt receipt) {
		this.admission = admission;
		this.identity = identity;
		this.subject = subject;
		this.receipt = receipt;
	}

	@Override
	public void configure(ResourceInfo resource, FeatureContext feature) {
		var method = resource.getResourceMethod();
		var resourceClass = resource.getResourceClass();
		validateDeclarations(resourceClass, resourceClass, method, new HashSet<>());
		var has = method.getAnnotation(Has.class);
		var context = contextBinding(resource, method);
		if (has == null) {
			if (context != null) {
				throw invalid(method, "@ContextId requires @Has");
			}
			return;
		}
		if (has.permission().isBlank()) {
			throw invalid(method, "permission must not be blank");
		}
		boolean httpMethod = false;
		for (var annotation : method.getAnnotations()) {
			httpMethod |= annotation.annotationType().isAnnotationPresent(HttpMethod.class);
		}
		if (!httpMethod) {
			throw invalid(method, "@Has must be declared on the HTTP endpoint implementation, not a locator or inherited route contract");
		}
		var scope = Scope.of(has.grant());
		if (context != null && scope == Scope.GLOBAL) {
			throw invalid(method, "global grants do not take a context");
		}
		if (context != null && context.path()
				&& pathOccurrences(resourceClass.getDeclaredAnnotation(Path.class), context.name(), true)
				+ pathOccurrences(method.getDeclaredAnnotation(Path.class), context.name(), false) > 1) {
			throw invalid(method, "duplicate @ContextId path-template name: " + context.name());
		}
		mappings.put(has.grant(), scope);
		if (started) {
			admission.validate(has.grant(), scope);
		}
		ContainerRequestFilter filter = request -> {
			var reactive = (ResteasyReactiveContainerRequestContext) request;
			var target = context == null ? null : VerifiedSubject.parse(context.read(reactive));
			reactive.suspend();
			identity.getDeferredIdentity().flatMap(verified -> VertxContextSupport.executeBlocking(() -> {
				var subjectId = subject.id(verified);
				if (scope != Scope.GUEST && subjectId == null) {
					return 401;
				}
				if ((scope == Scope.GUEST && subjectId != null) || (context != null && target == null)) {
					return 403;
				}
				if (!admission.allows(has.grant(), scope, has.permission(), subjectId, target)) {
					return 403;
				}
				receipt.grant(method, target);
				return 0;
			})).subscribe().with(status -> {
				if (status == 0) {
					reactive.resume();
				}
				else {
					request.abortWith(Response.status(status).build());
				}
			}, reactive::resume);
		};
		feature.register(filter, Priorities.AUTHORIZATION);
	}

	void validate(@Observes StartupEvent event) {
		started = true;
		mappings.forEach(admission::validate);
	}

	private static void validateDeclarations(Class<?> resourceClass, Class<?> type, Method endpoint, Set<Class<?>> visited) {
		if (type == null || !visited.add(type)) {
			return;
		}
		if (type.isAnnotationPresent(Has.class)) {
			throw invalid(endpoint, "@Has must be declared on the endpoint method, not the resource class or its hierarchy");
		}
		for (var declaration : type.getDeclaredMethods()) {
			if (declaration.equals(endpoint) ? type == resourceClass && !type.isInterface() && !endpoint.isBridge()
					: declaration.isBridge()) {
				continue;
			}
			if (!declaration.getName().equals(endpoint.getName()) || declaration.getParameterCount() != endpoint.getParameterCount()
					|| (!declaration.isAnnotationPresent(Has.class)
						&& Arrays.stream(declaration.getParameters()).noneMatch(p -> p.isAnnotationPresent(ContextId.class)))) {
				continue;
			}
			// An erased generic declaration can be routed through a bridge rather than an exact signature match.
			if (Arrays.equals(declaration.getParameterTypes(), endpoint.getParameterTypes())
					|| (type != endpoint.getDeclaringClass() && Arrays.stream(endpoint.getDeclaringClass().getDeclaredMethods())
						.anyMatch(bridge -> bridge.isBridge() && bridge.getName().equals(endpoint.getName())
							&& Arrays.equals(bridge.getParameterTypes(), declaration.getParameterTypes())
							&& bridgeMatches(bridge, endpoint)))) {
				throw invalid(endpoint, "inherited or ambiguous @Has/@ContextId declaration: " + declaration);
			}
		}
		for (var contract : type.getInterfaces()) {
			validateDeclarations(resourceClass, contract, endpoint, visited);
		}
		validateDeclarations(resourceClass, type.getSuperclass(), endpoint, visited);
	}

	private static boolean bridgeMatches(Method bridge, Method endpoint) {
		var bridgeParameters = bridge.getParameterTypes();
		var endpointParameters = endpoint.getParameterTypes();
		for (int i = 0; i < bridgeParameters.length; i++) {
			if (!bridgeParameters[i].isAssignableFrom(endpointParameters[i])) {
				return false;
			}
		}
		return true;
	}

	private static int pathOccurrences(Path path, String name, boolean prefix) {
		return path == null ? 0 : pathOccurrences(new URITemplate(path.value(), prefix), name);
	}

	private static int pathOccurrences(URITemplate path, String name) {
		int count = 0;
		if (path != null) {
			for (var component : path.components) {
				if (name.equals(component.name)) {
					count++;
				}
				if (component.names != null) {
					for (var candidate : component.names) {
						if (name.equals(candidate)) {
							count++;
						}
					}
				}
			}
		}
		return count;
	}

	private static Binding contextBinding(ResourceInfo resource, Method method) {
		Binding result = null;
		for (var parameter : method.getParameters()) {
			if (!parameter.isAnnotationPresent(ContextId.class)) {
				continue;
			}
			var path = parameter.getAnnotation(PathParam.class);
			var query = parameter.getAnnotation(QueryParam.class);
			if (result != null || parameter.getType() != String.class || (path == null) == (query == null)
					|| parameter.getAnnotations().length != 2 || method.isAnnotationPresent(Encoded.class)
					|| resource.getResourceClass().isAnnotationPresent(Encoded.class)
					|| method.getDeclaringClass().isAnnotationPresent(Encoded.class)) {
				throw invalid(method, "@ContextId requires exactly one plain String @PathParam or @QueryParam without modifiers");
			}
			String name = path != null ? path.value() : query.value();
			if (name.isBlank()) {
				throw invalid(method, "@ContextId parameter name must not be blank");
			}
			result = new Binding(path != null, name);
		}
		return result;
	}

	private static IllegalStateException invalid(Method method, String reason) {
		return new IllegalStateException("Invalid nabu-authz binding at " + method + ": " + reason);
	}

	private record Binding(boolean path, String name) {
		String read(ResteasyReactiveContainerRequestContext request) {
			if (!path) {
				List<String> values = request.getUriInfo().getQueryParameters().get(name);
				return values != null && values.size() == 1 ? values.getFirst() : null;
			}
			var context = (ResteasyReactiveRequestContext) request.getServerRequestContext();
			var target = context.getTarget();
			// Quarkus's path parameter index is keyed by name, so it cannot reveal duplicate template variables.
			if (pathOccurrences(target.getClassPath(), name) + pathOccurrences(target.getPath(), name) != 1
					|| context.getResourceLocatorPathParam(name, false) != null) {
				return null;
			}
			return context.getPathParameter(name, false);
		}
	}
}
