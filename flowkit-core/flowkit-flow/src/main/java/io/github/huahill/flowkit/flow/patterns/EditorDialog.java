package io.github.huahill.flowkit.flow.patterns;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.formlayout.FormLayout;
import com.vaadin.flow.component.html.Div;
import java.util.Objects;

/** A modal editor surface with responsive fields, validation feedback, and standard commands. */
public final class EditorDialog extends AdminDialog {

    private final FormLayout form = new FormLayout();
    private final Div validation = new Div();
    private final String titleKey;
    private final String primaryActionKey;

    public EditorDialog(String title, String primaryActionLabel, Runnable onPrimaryAction) {
        this(title, primaryActionLabel, onPrimaryAction, false);
    }

    private EditorDialog(String titleKey, String primaryActionKey, Runnable onPrimaryAction, boolean translated) {
        super(translated, new Button(), onPrimaryAction);
        this.titleKey = Objects.requireNonNull(titleKey);
        this.primaryActionKey = Objects.requireNonNull(primaryActionKey);
        // Form rows only stretch inside auto-responsive mode. Fixed steps leave a
        // paired row at the fields' intrinsic width, with empty space beside it.
        form.setAutoResponsive(true);
        form.setColumnWidth("12em");
        form.setMinColumns(1);
        form.setMaxColumns(2);
        form.setExpandColumns(true);
        form.setExpandFields(true);
        validation.getElement().setAttribute("role", "alert");
        validation.setVisible(false);
        primaryAction().addThemeVariants(ButtonVariant.PRIMARY);
        add(form, validation);
        updateSharedText();
    }

    public static EditorDialog translated(String titleKey, String primaryActionKey, Runnable onPrimaryAction) {
        return new EditorDialog(titleKey, primaryActionKey, onPrimaryAction, true);
    }

    public FormLayout getForm() { return form; }

    /** Places each field on its own full row. Pair related fields with {@link #addFormRow}. */
    public void addField(Component... fields) {
        form.add(fields);
        for (Component field : fields) {
            form.setColspan(field, 2);
        }
    }

    /** Places fields that belong together on one row. This is the only pairing declaration. */
    public void addFormRow(Component... fields) { form.addFormRow(fields); }
    public Button getPrimaryAction() { return primaryAction(); }
    public Button getCancelAction() { return cancelAction(); }

    public String getValidationMessage() { return validation.getText(); }
    public void showValidationMessage(String message) {
        validation.setText(Objects.requireNonNull(message));
        validation.setVisible(!message.isBlank());
    }

    @Override
    String resolveTitle() { return text(titleKey); }

    @Override
    String resolvePrimaryActionLabel() { return text(primaryActionKey); }
}
