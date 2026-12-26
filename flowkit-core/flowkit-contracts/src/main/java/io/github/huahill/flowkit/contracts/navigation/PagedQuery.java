package io.github.huahill.flowkit.contracts.navigation;

import java.io.Serializable;
import java.util.Map;

public record PagedQuery(int page, int pageSize, String sortField, boolean ascending, Map<String, String> filters)
        implements Serializable {
    public PagedQuery { if (page < 0 || pageSize < 1) throw new IllegalArgumentException("invalid page"); filters = Map.copyOf(filters); }
}
