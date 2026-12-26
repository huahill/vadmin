package io.github.huahill.flowkit.springjpa;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.hibernate.annotations.JavaType;

/// Marks a FlowKit identity UUID. The JDBC type depends on the dialect.
@Target({ElementType.FIELD, ElementType.METHOD})
@Retention(RetentionPolicy.RUNTIME)
@JavaType(IdentityUuidJavaType.class)
public @interface IdentityUuid {
}
