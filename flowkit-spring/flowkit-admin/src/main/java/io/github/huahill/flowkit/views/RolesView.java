package io.github.huahill.flowkit.views;

import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.combobox.ComboBox;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.textfield.TextField;
import com.vaadin.flow.i18n.LocaleChangeEvent;
import com.vaadin.flow.i18n.LocaleChangeObserver;
import com.vaadin.flow.router.HasDynamicTitle;
import io.github.huahill.flowkit.administration.AdministrationQueryService;
import io.github.huahill.flowkit.administration.RoleAdministrationService;
import io.github.huahill.flowkit.contracts.auth.AuthorizationService;
import io.github.huahill.flowkit.contracts.auth.CurrentUserProvider;
import io.github.huahill.flowkit.contracts.auth.PermissionCatalog;
import io.github.huahill.flowkit.contracts.auth.PermissionCode;
import io.github.huahill.flowkit.contracts.error.BusinessFailure;
import io.github.huahill.flowkit.flow.navigation.AdminIcon;
import io.github.huahill.flowkit.flow.navigation.AdminIconName;
import io.github.huahill.flowkit.flow.patterns.AdminPageFrame;
import io.github.huahill.flowkit.flow.patterns.CompactDataItem;
import io.github.huahill.flowkit.flow.patterns.DataWorkspace;
import io.github.huahill.flowkit.flow.patterns.DetailDialog;
import io.github.huahill.flowkit.flow.patterns.EditorDialog;
import io.github.huahill.flowkit.flow.patterns.OperationFeedback;
import io.github.huahill.flowkit.flow.patterns.PageHeader;
import io.github.huahill.flowkit.flow.patterns.PageToolbar;
import io.github.huahill.flowkit.flow.patterns.PagedGrid;
import io.github.huahill.flowkit.localiam.ConditionalOnSystemAdministration;
import io.github.huahill.flowkit.platform.access.GrantPermissionCommand;
import io.github.huahill.flowkit.platform.access.GrantPermissionUseCase;
import io.github.huahill.flowkit.runtime.spring.FlowBeanResolver;
import jakarta.annotation.security.PermitAll;
import java.util.Comparator;

@PermitAll
@org.springframework.stereotype.Component
@org.springframework.context.annotation.Scope(org.springframework.beans.factory.config.ConfigurableBeanFactory.SCOPE_PROTOTYPE)
@ConditionalOnSystemAdministration
public final class RolesView extends SystemAdministrationView implements LocaleChangeObserver, HasDynamicTitle {
    public static final PermissionCode REQUIRED_PERMISSION = PermissionCode.of("system:role:read");
    private static final PermissionCode GRANT = PermissionCode.of("system:role:grant");
    private static final PermissionCode CREATE = PermissionCode.of("system:role:create");

    private transient AdministrationQueryService queries;
    private transient PermissionCatalog catalog;
    private transient GrantPermissionUseCase grants;
    private transient RoleAdministrationService commands;

    private final Grid<AdministrationQueryService.RoleRow> grid = new Grid<>(AdministrationQueryService.RoleRow.class, false);
    private final Grid.Column<AdministrationQueryService.RoleRow> codeColumn;
    private final Grid.Column<AdministrationQueryService.RoleRow> permissionCountColumn;
    private final Grid.Column<AdministrationQueryService.RoleRow> actionsColumn;
    private final PagedGrid<AdministrationQueryService.RoleRow> pages;
    private final Button grantAction;
    private final Button revokeAction;
    private final Button createAction;

    public RolesView(CurrentUserProvider currentUser, AuthorizationService authorization,
                     AdministrationQueryService queries, PermissionCatalog catalog, GrantPermissionUseCase grants,
                     RoleAdministrationService commands) {
        super(currentUser, authorization);
        this.queries = queries;
        this.catalog = catalog;
        this.grants = grants;
        this.commands = commands;
        codeColumn = grid.addColumn(AdministrationQueryService.RoleRow::code).setAutoWidth(true);
        permissionCountColumn = grid.addColumn(AdministrationQueryService.RoleRow::permissionCount);
        actionsColumn = grid.addComponentColumn(this::detailsAction).setAutoWidth(true);
        grid.setSelectionMode(Grid.SelectionMode.NONE);
        grid.setSizeFull();
        var header = PageHeader.translated("system.roles.title", "system.roles.intent");
        var workspace = new DataWorkspace<>(grid);
        workspace.setCompactItemRenderer(this::compactItem, AdministrationQueryService.RoleRow::code);
        pages = new PagedGrid<>(workspace, query -> queries().roles(query), "code");
        workspace.setSelectionBarVisible(false);
        workspace.getElement().setAttribute("data-testid", "roles-workspace");
        workspace.setFooter(pages.getPaginationBar());
        grantAction = new Button();
        grantAction.addClickListener(event -> grantDialog().open());
        grantAction.setVisible(authorization().hasPermission(requireCurrentUser(), GRANT));
        revokeAction = new Button();
        revokeAction.addClickListener(event -> revokeDialog().open());
        revokeAction.setVisible(authorization().hasPermission(requireCurrentUser(), GRANT));
        var toolbar = new PageToolbar();
        toolbar.getElement().setAttribute("data-testid", "roles-toolbar");
        toolbar.addAction(grantAction);
        toolbar.addAction(revokeAction);
        createAction = new Button(AdminIcon.of(AdminIconName.ADD), event -> createRole());
        createAction.setVisible(authorization().hasPermission(requireCurrentUser(), CREATE));
        toolbar.setPrimaryAction(createAction);

        var frame = new AdminPageFrame(header, toolbar, workspace);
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

    private PermissionCatalog catalog() {
        if (catalog == null) {
            catalog = FlowBeanResolver.resolve(PermissionCatalog.class);
        }
        return catalog;
    }

    private GrantPermissionUseCase grants() {
        if (grants == null) {
            grants = FlowBeanResolver.resolve(GrantPermissionUseCase.class);
        }
        return grants;
    }

    private RoleAdministrationService commands() {
        if (commands == null) {
            commands = FlowBeanResolver.resolve(RoleAdministrationService.class);
        }
        return commands;
    }

    private Button detailsAction(AdministrationQueryService.RoleRow role) {
        var details = new Button(AdminIcon.of(AdminIconName.EYE), event -> showDetails(role));
        details.setTooltipText(getTranslation("system.roles.details"));
        details.setAriaLabel(getTranslation("system.roles.details-aria", role.code()));
        return details;
    }

    private CompactDataItem compactItem(AdministrationQueryService.RoleRow role) {
        var item = new CompactDataItem(role.code());
        item.addMetadata(getTranslation("system.roles.permission-count"), Long.toString(role.permissionCount()));
        var details = new Button(getTranslation("system.roles.details"), AdminIcon.of(AdminIconName.EYE),
                event -> showDetails(role));
        details.addThemeVariants(ButtonVariant.TERTIARY);
        item.addActions(details);
        return item;
    }

    private void showDetails(AdministrationQueryService.RoleRow role) {
        var dialog = DetailDialog.translated("system.roles.details-title");
        dialog.addField(getTranslation("system.roles.code"), role.code());
        dialog.addField(getTranslation("system.roles.permission-count"), Long.toString(role.permissionCount()));
        dialog.addField(getTranslation("system.roles.granted-permissions"), String.join(", ", role.permissionCodes()));
        dialog.open();
    }

    @Override
    protected PermissionCode requiredPermission() {
        return REQUIRED_PERMISSION;
    }

    private void createRole() {
        var code = new TextField(getTranslation("system.roles.code"));
        code.setRequired(true);
        code.setMaxLength(120);
        var dialog = EditorDialog.translated("system.roles.create", "system.users.save", () -> { });
        dialog.addField(code);
        dialog.getPrimaryAction().addClickListener(event -> {
            try {
                commands().create(requireCurrentUser(), code.getValue());
                dialog.close();
                pages.refresh();
            } catch (BusinessFailure failure) {
                ViewBusinessFailureHandler.handle(failure, validation -> dialog.showValidationMessage(getTranslation(
                        "already-exists".equals(validation.fieldErrors().get("code"))
                                ? "system.roles.already-exists" : "system.roles.required")));
            }
        });
        dialog.open();
    }

    private EditorDialog grantDialog() {
        var feedback = new OperationFeedback();
        var role = new ComboBox<String>(getTranslation("system.roles.role"));
        role.setItems(queries().roles().stream().map(AdministrationQueryService.RoleRow::code).toList());
        var permission = new ComboBox<PermissionCode>(getTranslation("system.roles.permission"));
        permission.setItems(catalog().all().stream().sorted(Comparator.comparing(PermissionCode::value)).toList());
        permission.setItemLabelGenerator(PermissionCode::value);
        var dialog = EditorDialog.translated("system.roles.grant", "system.roles.save-grant", () -> { });
        dialog.getPrimaryAction().setEnabled(false);
        dialog.getPrimaryAction().addClickListener(event -> {
            grants().grant(requireCurrentUser(), new GrantPermissionCommand(role.getValue(), permission.getValue()));
            dialog.close();
            pages.refresh();
            feedback.success(getTranslation("system.roles.granted-success"));
        });
        role.addValueChangeListener(event -> updateGrantAvailability(dialog, role, permission));
        permission.addValueChangeListener(event -> updateGrantAvailability(dialog, role, permission));
        dialog.addFormRow(role, permission);
        return dialog;
    }

    private EditorDialog revokeDialog() {
        var feedback = new OperationFeedback();
        var role = new ComboBox<AdministrationQueryService.RoleRow>(getTranslation("system.roles.role"));
        role.setItems(queries().roles());
        role.setItemLabelGenerator(AdministrationQueryService.RoleRow::code);
        var permission = new ComboBox<String>(getTranslation("system.roles.permission"));
        var dialog = EditorDialog.translated("system.roles.revoke", "system.roles.save-revoke", () -> { });
        dialog.getPrimaryAction().setEnabled(false);
        dialog.getPrimaryAction().addClickListener(event -> {
            try {
                grants().revoke(requireCurrentUser(), new GrantPermissionCommand(role.getValue().code(),
                        PermissionCode.of(permission.getValue())));
            } catch (BusinessFailure failure) {
                ViewBusinessFailureHandler.handle(failure, validation -> dialog.showValidationMessage(getTranslation(
                        "last-administrator-permission".equals(validation.fieldErrors().get("permissionCode"))
                                ? "system.roles.last-administrator-permission" : "system.roles.required")));
                return;
            }
            dialog.close();
            pages.refresh();
            feedback.success(getTranslation("system.roles.revoked-success"));
        });
        role.addValueChangeListener(event -> {
            var selected = event.getValue();
            permission.setItems(selected == null ? java.util.List.of() : selected.permissionCodes());
            permission.clear();
            updateRevokeAvailability(dialog, role, permission);
        });
        permission.addValueChangeListener(event -> updateRevokeAvailability(dialog, role, permission));
        dialog.addFormRow(role, permission);
        return dialog;
    }

    private void updateRevokeAvailability(EditorDialog dialog, ComboBox<AdministrationQueryService.RoleRow> role,
                                          ComboBox<String> permission) {
        dialog.getPrimaryAction().setEnabled(role.getValue() != null && permission.getValue() != null);
    }

    private void updateGrantAvailability(EditorDialog dialog, ComboBox<String> role,
                                         ComboBox<PermissionCode> permission) {
        dialog.getPrimaryAction().setEnabled(role.getValue() != null && permission.getValue() != null);
    }

    @Override public void localeChange(LocaleChangeEvent event) { updateText(); pages.refresh(); updateBrowserTitle(); }

    @Override public String getPageTitle() { return getTranslation("system.roles.title"); }

    private void updateText() {
        codeColumn.setHeader(getTranslation("system.roles.code"));
        permissionCountColumn.setHeader(getTranslation("system.roles.permission-count"));
        actionsColumn.setHeader(getTranslation("system.roles.actions"));
        grantAction.setText(getTranslation("system.roles.grant"));
        revokeAction.setText(getTranslation("system.roles.revoke"));
        createAction.setText(getTranslation("system.roles.create"));
    }

    private void updateBrowserTitle() { getUI().ifPresent(ui -> ui.getPage().setTitle(getPageTitle())); }
}
