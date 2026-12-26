package io.github.huahill.flowkit.contracts.audit;

public interface AuditSink { void append(AuditEvent event); }
