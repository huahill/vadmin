package io.huahill.flowkit.contracts.audit;

@FunctionalInterface
public interface CorrelationIdProvider {
    String currentCorrelationId();
}
