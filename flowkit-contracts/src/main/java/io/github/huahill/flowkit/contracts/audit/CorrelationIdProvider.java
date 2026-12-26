package io.github.huahill.flowkit.contracts.audit;

@FunctionalInterface
public interface CorrelationIdProvider {
    String currentCorrelationId();
}
