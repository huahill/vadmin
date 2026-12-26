package io.github.huahill.flowkit.springsecurity.ui;

import com.vaadin.flow.component.AttachEvent;
import com.vaadin.flow.component.html.Anchor;
import com.vaadin.flow.component.html.H1;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.login.LoginI18n;
import com.vaadin.flow.component.login.AbstractLogin.LoginEvent;
import com.vaadin.flow.component.login.LoginOverlay;
import com.vaadin.flow.i18n.LocaleChangeEvent;
import com.vaadin.flow.i18n.LocaleChangeObserver;
import com.vaadin.flow.router.HasDynamicTitle;
import com.vaadin.flow.router.BeforeEnterEvent;
import com.vaadin.flow.router.BeforeEnterObserver;
import com.vaadin.flow.router.Route;
import com.vaadin.flow.server.VaadinServletRequest;
import com.vaadin.flow.server.VaadinServletResponse;
import com.vaadin.flow.server.auth.AnonymousAllowed;
import io.github.huahill.flowkit.brand.AdminBrandProperties;
import io.github.huahill.flowkit.runtime.spring.FlowBeanResolver;
import io.github.huahill.flowkit.springsecurity.LocalLoginAvailability;
import io.github.huahill.flowkit.springsecurity.OidcLoginAvailability;
import io.github.huahill.flowkit.springsecurity.auth.LocalLoginAuthenticator;

@Route(value = "login", autoLayout = false)
@AnonymousAllowed
public final class LoginView extends com.vaadin.flow.component.orderedlayout.VerticalLayout implements BeforeEnterObserver, LocaleChangeObserver, HasDynamicTitle {
    private final Span deniedMessage = new Span();
    private final LoginOverlay login = new LoginOverlay();
    private final Anchor oidcLogin;
    private final boolean localLogin;
    private final String productName;
    private transient LocalLoginAuthenticator localLoginAuthenticator;

    public LoginView(OidcLoginAvailability oidcLoginAvailability, LocalLoginAuthenticator localLoginAuthenticator,
                     LocalLoginAvailability localLoginAvailability, AdminBrandProperties brand) {
        this.localLoginAuthenticator = localLoginAuthenticator;
        localLogin = localLoginAvailability.available();
        productName = brand.getName();
        if (localLogin) {
            login.addLoginListener(this::authenticateLocally);
        }
        oidcLogin = oidcLoginAvailability.isAvailable()
                ? new Anchor(oidcAuthorizationUrl(oidcLoginAvailability.registrationId())) : null;
        if (oidcLogin != null) {
            oidcLogin.getElement().setAttribute("router-ignore", true);
        }
        deniedMessage.setVisible(false);
        if (localLogin) {
            login.getCustomFormArea().add(deniedMessage);
            if (oidcLogin != null) {
                login.getFooter().add(oidcLogin);
            }
            add(login);
        } else {
            add(new H1(productName));
            add(deniedMessage);
            if (oidcLogin != null) {
                add(oidcLogin);
            }
        }
        updateText();
    }
    @Override protected void onAttach(AttachEvent attachEvent) {
        super.onAttach(attachEvent);
        if (localLogin) {
            login.setOpened(true);
        }
    }
    @Override public void beforeEnter(BeforeEnterEvent event) {
        var errors = event.getLocation().getQueryParameters().getParameters()
                .getOrDefault("error", java.util.List.of());
        var denied = errors.contains("access-denied");
        deniedMessage.setVisible(denied);
        if (localLogin) {
            login.setError(!errors.isEmpty() && !denied);
        }
        if (denied) deniedMessage.setText(getTranslation("flow.login.denied"));
    }
    @Override public void localeChange(LocaleChangeEvent event) { updateText(); updateBrowserTitle(); }
    @Override public String getPageTitle() { return getTranslation("flow.login.title"); }
    private void updateText() {
        if (localLogin) {
            login.setI18n(loginI18n());
        }
        if (oidcLogin != null) oidcLogin.setText(getTranslation("flow.login.sso"));
        if (deniedMessage.isVisible()) deniedMessage.setText(getTranslation("flow.login.denied"));
    }

    private LoginI18n loginI18n() {
        var i18n = LoginI18n.createDefault();
        var header = new LoginI18n.Header();
        header.setTitle(productName);
        header.setDescription("");
        i18n.setHeader(header);
        i18n.getForm().setTitle(getTranslation("flow.login.form.title"));
        i18n.getForm().setUsername(getTranslation("flow.login.form.username"));
        i18n.getForm().setPassword(getTranslation("flow.login.form.password"));
        i18n.getForm().setSubmit(getTranslation("flow.login.form.submit"));
        i18n.getForm().setForgotPassword(getTranslation("flow.login.form.forgot-password"));
        i18n.getErrorMessage().setTitle(getTranslation("flow.login.error.title"));
        i18n.getErrorMessage().setMessage(getTranslation("flow.login.error.message"));
        i18n.getErrorMessage().setUsername(getTranslation("flow.login.error.username"));
        i18n.getErrorMessage().setPassword(getTranslation("flow.login.error.password"));
        return i18n;
    }

    private void authenticateLocally(LoginEvent event) {
        var request = VaadinServletRequest.getCurrent();
        var response = VaadinServletResponse.getCurrent();
        var authenticator = localLoginAuthenticator != null
                ? localLoginAuthenticator
                : (localLoginAuthenticator = FlowBeanResolver.resolve(LocalLoginAuthenticator.class));
        if (request == null || response == null || !authenticator.authenticate(event.getUsername(), event.getPassword(),
                request.getHttpServletRequest(), response.getHttpServletResponse())) {
            login.setError(true);
            return;
        }
        getUI().ifPresent(ui -> ui.getPage().setLocation(postLoginBrowserLocation()));
    }

    /**
     * Path-relative home. Root-absolute {@code /} is resolved against the
     * browser origin, so a reverse-proxy prefix stripped before this process
     * is lost.
     */
    static String postLoginBrowserLocation() {
        return ".";
    }

    private static String oidcAuthorizationUrl(String registrationId) {
        return "oauth2/authorization/" + registrationId;
    }

    private void updateBrowserTitle() { getUI().ifPresent(ui -> ui.getPage().setTitle(getPageTitle())); }
}
