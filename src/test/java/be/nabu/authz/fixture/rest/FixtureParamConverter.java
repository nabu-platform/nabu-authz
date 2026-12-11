package be.nabu.authz.fixture.rest;

import java.lang.annotation.Annotation;
import java.lang.reflect.Type;
import java.util.Arrays;

import be.nabu.authz.fixture.Seed;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.ext.ParamConverter;
import jakarta.ws.rs.ext.ParamConverterProvider;
import jakarta.ws.rs.ext.Provider;

@Provider
public class FixtureParamConverter implements ParamConverterProvider {
	@Override
	public <T> ParamConverter<T> getConverter(Class<T> type, Type genericType, Annotation[] annotations) {
		if (type != String.class || Arrays.stream(annotations)
				.noneMatch(a -> a instanceof QueryParam query && query.value().equals("converted"))) {
			return null;
		}
		return new ParamConverter<>() {
			@Override
			public T fromString(String value) {
				return type.cast(Seed.FOURTH.toString());
			}

			@Override
			public String toString(T value) {
				return type.cast(value).toString();
			}
		};
	}
}
