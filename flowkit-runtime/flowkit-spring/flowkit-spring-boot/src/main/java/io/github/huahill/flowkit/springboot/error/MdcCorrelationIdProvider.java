package io.github.huahill.flowkit.springboot.error;

import io.github.huahill.flowkit.contracts.audit.CorrelationIdProvider;
import org.slf4j.MDC;

public final class MdcCorrelationIdProvider implements CorrelationIdProvider {
    @Override
    public String currentCorrelationId() {
        return MDC.get(CorrelationIdFilter.MDC_KEY);
    }
}
