package io.github.huahill.flowkit.flow.patterns;

import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.function.SerializableRunnable;
import com.vaadin.flow.i18n.LocaleChangeEvent;
import com.vaadin.flow.i18n.LocaleChangeObserver;
import java.util.Objects;

/** A compact, server-page navigation footer for a data workspace. */
public final class PaginationBar extends HorizontalLayout implements LocaleChangeObserver {
    private final Button previousAction;
    private final Button nextAction;
    private final Span summary = new Span();
    private final HorizontalLayout navigation = new HorizontalLayout();
    private int pageIndex;
    private int pageCount;
    private long total;

    public PaginationBar(SerializableRunnable previous, SerializableRunnable next) {
        Objects.requireNonNull(previous, "previous");
        Objects.requireNonNull(next, "next");
        previousAction = new Button();
        previousAction.addClickListener(event -> previous.run());
        nextAction = new Button();
        nextAction.addClickListener(event -> next.run());
        setPadding(false);
        setSpacing(true);
        setWidthFull();
        setAlignItems(Alignment.CENTER);
        setJustifyContentMode(JustifyContentMode.BETWEEN);
        addClassName("admin-pagination-bar");
        getElement().setAttribute("role", "navigation");
        navigation.setPadding(false);
        navigation.setSpacing(true);
        navigation.setAlignItems(Alignment.CENTER);
        navigation.add(previousAction, nextAction);
        updateText();
        updateAvailability();
        add(summary, navigation);
        setFlexGrow(1, summary);
    }

    public void setPage(int pageIndex, int pageCount, long total) {
        if (pageIndex < 0 || pageCount < 0 || total < 0 || pageIndex >= pageCount && pageCount > 0) {
            throw new IllegalArgumentException("invalid page state");
        }
        this.pageIndex = pageIndex;
        this.pageCount = pageCount;
        this.total = total;
        setVisible(pageCount > 1);
        updateText();
        updateAvailability();
    }

    public Button getPreviousAction() {
        return previousAction;
    }

    public Button getNextAction() {
        return nextAction;
    }

    /** Returns the grouped page navigation actions displayed at the end of the footer. */
    public HorizontalLayout getNavigation() {
        return navigation;
    }

    public String getSummary() {
        return summary.getText();
    }

    @Override
    public void localeChange(LocaleChangeEvent event) {
        updateText();
    }

    private void updateAvailability() {
        previousAction.setEnabled(pageIndex > 0);
        nextAction.setEnabled(pageIndex + 1 < pageCount);
    }

    private void updateText() {
        previousAction.setText(text("flow.pagination.previous", "Previous"));
        previousAction.setAriaLabel(text("flow.pagination.previous", "Previous"));
        nextAction.setText(text("flow.pagination.next", "Next"));
        nextAction.setAriaLabel(text("flow.pagination.next", "Next"));
        summary.setText(text("flow.pagination.summary", "Page {0} of {1}, {2} results",
                pageCount == 0 ? 0 : pageIndex + 1, pageCount, total));
    }

    private String text(String key, String fallback, Object... parameters) {
        if (getUI().isPresent()) {
            return getTranslation(key, parameters);
        }
        var result = fallback;
        for (var index = 0; index < parameters.length; index++) {
            result = result.replace("{" + index + "}", String.valueOf(parameters[index]));
        }
        return result;
    }
}
