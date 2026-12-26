package io.github.huahill.flowkit.flow.patterns;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.HasSize;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import java.util.Objects;

/** Composes the shared header, optional controls, and work area of an administration page. */
public final class AdminPageFrame extends VerticalLayout {
    public AdminPageFrame(PageHeader header, PageToolbar controls, Component workspace) {
        setSizeFull();
        setPadding(true);
        setSpacing(true);
        addClassName("admin-page-frame");

        var pageHeader = Objects.requireNonNull(header);
        var pageWorkspace = Objects.requireNonNull(workspace);
        pageHeader.addClassName("admin-page-header");
        pageWorkspace.addClassName("admin-page-workspace");
        sizeWorkspaceToRemainingSpace(pageWorkspace);
        add(pageHeader);
        if (controls != null) {
            controls.addClassName("admin-page-controls");
            add(controls);
        }
        add(pageWorkspace);
        expand(pageWorkspace);
    }

    /**
     * Keeps the work area in the space below the header and controls.
     * A height of {@code 100%} would size it to the whole frame and make the app layout
     * scroll in addition to the grid.
     */
    private static void sizeWorkspaceToRemainingSpace(Component workspace) {
        if (workspace instanceof HasSize sized) {
            sized.setWidthFull();
            sized.setHeight(null);
            sized.setMinHeight("0");
            return;
        }
        var style = workspace.getElement().getStyle();
        style.set("width", "100%");
        style.set("height", null);
        style.set("min-height", "0");
    }
}
