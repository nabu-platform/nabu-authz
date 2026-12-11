package be.nabu.authz.rest;

import java.lang.reflect.Method;
import java.util.UUID;

import be.nabu.authz.api.ContextId;
import be.nabu.authz.api.Has;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.RequestScoped;
import jakarta.inject.Inject;
import jakarta.interceptor.AroundInvoke;
import jakarta.interceptor.Interceptor;
import jakarta.interceptor.InvocationContext;
import jakarta.ws.rs.ForbiddenException;

@Has
@Interceptor
@Priority(Interceptor.Priority.PLATFORM_BEFORE)
class HasInvocation {
	@Inject
	private AdmissionReceipt receipt;

	@AroundInvoke
	Object guard(InvocationContext invocation) throws Exception {
		var method = invocation.getMethod();
		var admission = receipt.take();
		if (admission == null || !admission.method().equals(method)) {
			throw new IllegalStateException("No nabu-authz REST admission for " + method);
		}
		// Check the actual argument too: a host ParamConverter must not retarget an admitted call.
		var parameters = method.getParameters();
		for (int i = 0; i < parameters.length; i++) {
			if (parameters[i].isAnnotationPresent(ContextId.class)
					&& (admission.target() == null || !admission.target().equals(VerifiedSubject.parse((String) invocation.getParameters()[i])))) {
				throw new ForbiddenException();
			}
		}
		return invocation.proceed();
	}
}

@RequestScoped
class AdmissionReceipt {
	private Match match;

	void grant(Method method, UUID target) {
		match = new Match(method, target);
	}

	Match take() {
		var granted = match;
		match = null;
		return granted;
	}

	record Match(Method method, UUID target) {
	}
}
