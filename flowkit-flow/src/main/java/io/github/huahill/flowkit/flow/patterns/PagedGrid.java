package io.github.huahill.flowkit.flow.patterns;

import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.data.provider.SortDirection;
import com.vaadin.flow.function.SerializableConsumer;
import com.vaadin.flow.function.SerializableSupplier;
import io.github.huahill.flowkit.contracts.navigation.PagedQuery;
import io.github.huahill.flowkit.contracts.navigation.PagedResult;
import java.io.IOException;
import java.io.ObjectInputStream;
import java.io.Serial;
import java.io.Serializable;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Binds a data workspace and pager to one server-side page at a time. */
public final class PagedGrid<T> implements Serializable {
    @Serial
    private static final long serialVersionUID = 1L;

    @FunctionalInterface
    public interface PageLoader<T> extends Serializable {
        PagedResult<T> load(PagedQuery query);
    }

    private final Grid<T> grid;
    private final SerializableConsumer<List<T>> itemsTarget;
    private final PageLoader<T> loader;
    private final SerializableSupplier<Map<String, String>> filters;
    private final String defaultSortField;
    private final PaginationBar paginationBar;
    private transient Map<PagedQuery, PagedResult<T>> cache = new HashMap<>();
    private PagedResult<T> currentResult = new PagedResult<>(List.of(), 0);
    private int currentPage;
    private String sortField;
    private boolean ascending = true;

    public PagedGrid(Grid<T> grid, PageLoader<T> loader, String defaultSortField) {
        this(grid, grid::setItems, loader, Map::of, defaultSortField);
    }

    public PagedGrid(Grid<T> grid, PageLoader<T> loader, SerializableSupplier<Map<String, String>> filters,
                     String defaultSortField) {
        this(grid, grid::setItems, loader, filters, defaultSortField);
    }

    public PagedGrid(DataWorkspace<T> workspace, PageLoader<T> loader, String defaultSortField) {
        this(workspace, loader, Map::of, defaultSortField);
    }

    public PagedGrid(DataWorkspace<T> workspace, PageLoader<T> loader,
                     SerializableSupplier<Map<String, String>> filters, String defaultSortField) {
        this(Objects.requireNonNull(workspace).getGrid(), workspace::setItems, loader, filters, defaultSortField);
    }

    private PagedGrid(Grid<T> grid, SerializableConsumer<List<T>> itemsTarget,
                      PageLoader<T> loader, SerializableSupplier<Map<String, String>> filters,
                      String defaultSortField) {
        this.grid = Objects.requireNonNull(grid);
        this.itemsTarget = Objects.requireNonNull(itemsTarget);
        this.loader = Objects.requireNonNull(loader);
        this.filters = Objects.requireNonNull(filters);
        this.defaultSortField = Objects.requireNonNull(defaultSortField);
        this.sortField = defaultSortField;
        grid.setPageSize(50);
        grid.setEmptyStateText(grid.getTranslation("flow.grid.empty"));
        paginationBar = new PaginationBar(this::showPreviousPage, this::showNextPage);
        grid.addSortListener(event -> {
            var order = event.getSortOrder().stream().findFirst();
            sortField = order.map(item -> item.getSorted().getKey())
                    .filter(Objects::nonNull)
                    .orElse(this.defaultSortField);
            ascending = order.map(item -> item.getDirection() == SortDirection.ASCENDING).orElse(true);
            currentPage = 0;
            loadCurrentPage();
        });
        loadCurrentPage();
    }

    public PaginationBar getPaginationBar() {
        return paginationBar;
    }

    public List<T> getCurrentPageItems() {
        return currentResult.items();
    }

    /** Reloads the first server page after caller-owned filter or data changes. */
    public void refresh() {
        cache().clear();
        currentPage = 0;
        loadCurrentPage();
    }

    PagedResult<T> load(PagedQuery query) {
        return cache().computeIfAbsent(query, loader::load);
    }

    void loadCurrentPage() {
        currentResult = load(queryForCurrentPage());
        var pageCount = pageCount(currentResult.total());
        if (pageCount > 0 && currentPage >= pageCount) {
            currentPage = pageCount - 1;
            currentResult = load(queryForCurrentPage());
            pageCount = pageCount(currentResult.total());
        }
        itemsTarget.accept(currentResult.items());
        paginationBar.setPage(currentPage, pageCount, currentResult.total());
    }

    private Map<PagedQuery, PagedResult<T>> cache() {
        if (cache == null) {
            cache = new HashMap<>();
        }
        return cache;
    }

    private void showPreviousPage() {
        if (currentPage > 0) {
            currentPage--;
            loadCurrentPage();
        }
    }

    private void showNextPage() {
        if (currentPage + 1 < pageCount(currentResult.total())) {
            currentPage++;
            loadCurrentPage();
        }
    }

    private PagedQuery queryForCurrentPage() {
        return new PagedQuery(currentPage, grid.getPageSize(), sortField, ascending, filters.get());
    }

    private int pageCount(long total) {
        return Math.toIntExact((total + grid.getPageSize() - 1) / grid.getPageSize());
    }

    @Serial
    private void readObject(ObjectInputStream input) throws IOException, ClassNotFoundException {
        input.defaultReadObject();
        cache = new HashMap<>();
    }
}
