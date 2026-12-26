package io.github.huahill.flowkit.contracts.navigation;

import java.io.Serializable;
import java.util.List;

public record PagedResult<T>(List<T> items, long total) implements Serializable {
    public PagedResult { items = List.copyOf(items); }
}
