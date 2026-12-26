package io.github.huahill.flowkit.views;

import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.function.ValueProvider;
import com.vaadin.flow.i18n.LocaleChangeEvent;
import com.vaadin.flow.i18n.LocaleChangeObserver;
import com.vaadin.flow.router.HasDynamicTitle;
import io.github.huahill.flowkit.administration.AdministrationQueryService;
import io.github.huahill.flowkit.contracts.auth.AuthorizationService;
import io.github.huahill.flowkit.contracts.auth.CurrentUserProvider;
import io.github.huahill.flowkit.contracts.auth.PermissionCode;
import io.github.huahill.flowkit.flow.patterns.AdminPageFrame;
import io.github.huahill.flowkit.flow.patterns.CompactDataItem;
import io.github.huahill.flowkit.flow.patterns.DataWorkspace;
import io.github.huahill.flowkit.flow.patterns.PageHeader;
import io.github.huahill.flowkit.flow.patterns.PagedGrid;
import io.github.huahill.flowkit.localiam.ConditionalOnSystemAdministration;
import io.github.huahill.flowkit.runtime.spring.FlowBeanResolver;
import jakarta.annotation.security.PermitAll;

@PermitAll
@org.springframework.stereotype.Component
@org.springframework.context.annotation.Scope(org.springframework.beans.factory.config.ConfigurableBeanFactory.SCOPE_PROTOTYPE)
@ConditionalOnSystemAdministration
public final class PermissionsView extends SystemAdministrationView implements LocaleChangeObserver, HasDynamicTitle {
    public static final PermissionCode REQUIRED_PERMISSION = PermissionCode.of("system:permission:read");

    private transient AdministrationQueryService queries;
    private final Grid<AdministrationQueryService.PermissionRow> grid = new Grid<>(AdministrationQueryService.PermissionRow.class, false);
    private final Grid.Column<AdministrationQueryService.PermissionRow> codeColumn;
    private final Grid.Column<AdministrationQueryService.PermissionRow> sourceColumn;
    private final PagedGrid<AdministrationQueryService.PermissionRow> pages;

    public PermissionsView(CurrentUserProvider currentUser, AuthorizationService authorization,
                           AdministrationQueryService queries) {
        super(currentUser, authorization);
        this.queries = queries;
        codeColumn = grid.addColumn(AdministrationQueryService.PermissionRow::code).setAutoWidth(true);
        // Explicit ValueProvider avoids JDK SerializedLambda cyclic-deserialization ClassCastException
        // inside Vaadin Grid.$deserializeLambda$ during Redis session failover.
        sourceColumn = grid.addColumn(new ValueProvider<AdministrationQueryService.PermissionRow, String>() {
            @Override
            public String apply(AdministrationQueryService.PermissionRow permission) {
                return permission.systemManaged()
                        ? getTranslation("system.permissions.system-managed")
                        : getTranslation("system.permissions.custom");
            }
        });
        grid.setSelectionMode(Grid.SelectionMode.NONE);
        grid.setSizeFull();
        var header = PageHeader.translated("system.permissions.title", "system.permissions.intent");
        var workspace = new DataWorkspace<>(grid);
        workspace.setCompactItemRenderer(this::compactItem, AdministrationQueryService.PermissionRow::code);
        pages = new PagedGrid<>(workspace, query -> queries().permissions(query), "code");
        workspace.setSelectionBarVisible(false);
        workspace.getElement().setAttribute("data-testid", "permissions-workspace");
        workspace.setFooter(pages.getPaginationBar());
        var frame = new AdminPageFrame(header, null, workspace);
        add(frame);
        expand(frame);
        updateText();
    }

    private AdministrationQueryService queries() {
        if (queries == null) {
            queries = FlowBeanResolver.resolve(AdministrationQueryService.class);
        }
        return queries;
    }

    private CompactDataItem compactItem(AdministrationQueryService.PermissionRow permission) {
        var item = new CompactDataItem(permission.code());
        item.setStatus(getTranslation(permission.systemManaged()
                ? "system.permissions.system-managed" : "system.permissions.custom"));
        return item;
    }

    @Override protected PermissionCode requiredPermission() { return REQUIRED_PERMISSION; }

    @Override public void localeChange(LocaleChangeEvent event) { updateText(); pages.refresh(); updateBrowserTitle(); }

    @Override public String getPageTitle() { return getTranslation("system.permissions.title"); }

    private void updateText() {
        codeColumn.setHeader(getTranslation("system.permissions.code"));
        sourceColumn.setHeader(getTranslation("system.permissions.source"));
    }

    private void updateBrowserTitle() { getUI().ifPresent(ui -> ui.getPage().setTitle(getPageTitle())); }
}
