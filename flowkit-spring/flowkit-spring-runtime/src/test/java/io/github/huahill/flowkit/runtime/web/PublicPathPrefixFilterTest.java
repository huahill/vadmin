package io.github.huahill.flowkit.runtime.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import jakarta.servlet.ServletContext;
import jakarta.servlet.ServletException;
import jakarta.servlet.SessionCookieConfig;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.boot.web.servlet.ServletContextInitializer;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class PublicPathPrefixFilterTest {

    private final WebApplicationContextRunner contextRunner = new WebApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(PublicPathPrefixAutoConfiguration.class));

    @Test
    void leavesRedirectsUnchangedWhenPrefixIsEmpty() throws Exception {
        MockHttpServletRequest request = requestForPublicHost();
        MockHttpServletResponse response = new MockHttpServletResponse();

        new PublicPathPrefixFilter("").doFilter(request, response, (req, res) -> {
            assertThat(res).isSameAs(response);
            ((HttpServletResponse) res).sendRedirect("http://ci.example/login");
        });

        assertThat(response.getRedirectedUrl()).isEqualTo("http://ci.example/login");
    }

    @Test
    void leavesResponsesUnchangedWhenDisabledEvenWithPathConfigured() throws Exception {
        var props = new PublicPathPrefixProperties();
        props.setEnabled(false);
        props.setPath("/rdc-ci");
        MockHttpServletRequest request = requestForPublicHost();
        MockHttpServletResponse response = new MockHttpServletResponse();

        new PublicPathPrefixFilter(props).doFilter(request, response, (req, res) -> {
            assertThat(res).isSameAs(response);
            ((HttpServletResponse) res).sendRedirect("/login");
        });

        assertThat(response.getRedirectedUrl()).isEqualTo("/login");
    }

    @Test
    void turnsSameHostAbsoluteRedirectIntoPrefixedPath() throws Exception {
        MockHttpServletResponse response = redirect("http://ci.example/login");

        assertThat(response.getStatus()).isEqualTo(302);
        assertThat(response.getHeader("Location")).isEqualTo("/rdc-ci/login");
    }

    @Test
    void prefixesRootRelativeLocationAndKeepsQueryAndFragment() throws Exception {
        MockHttpServletResponse response = redirect("/login?error#section");

        assertThat(response.getHeader("Location")).isEqualTo("/rdc-ci/login?error#section");
    }

    @Test
    void doesNotDoublePrefixLocationThatAlreadyHasPublicPrefix() throws Exception {
        MockHttpServletResponse response = redirect("http://ci.example/rdc-ci/login");

        assertThat(response.getHeader("Location")).isEqualTo("/rdc-ci/login");
    }

    @Test
    void leavesForeignHostRelativeAndDifferentPortRedirectsUnchanged() throws Exception {
        String identityProvider = "https://idp.example/oauth2/authorize?client_id=flowkit";
        assertThat(redirect(identityProvider).getHeader("Location")).isEqualTo(identityProvider);
        assertThat(redirect("login").getHeader("Location")).isEqualTo("login");
        assertThat(redirect("http://ci.example:8080/login").getHeader("Location"))
                .isEqualTo("http://ci.example:8080/login");
    }

    @Test
    void scopesRootCookiesToPublicPrefix() throws Exception {
        MockHttpServletRequest request = requestForPublicHost();
        MockHttpServletResponse response = new MockHttpServletResponse();

        new PublicPathPrefixFilter("/rdc-ci/").doFilter(request, response, (req, res) -> {
            HttpServletResponse http = (HttpServletResponse) res;
            http.addHeader("Set-Cookie", "JSESSIONID=abc; Path=/; HttpOnly");
            http.addHeader("Set-Cookie", "OTHER=1; Path=/vaadin; HttpOnly");
            Cookie session = new Cookie("SESSION", "value");
            session.setPath("/");
            http.addCookie(session);
        });

        assertThat(response.getHeaders("Set-Cookie")).contains(
                "JSESSIONID=abc; Path=/rdc-ci; HttpOnly",
                "OTHER=1; Path=/vaadin; HttpOnly");
        assertThat(response.getCookie("SESSION").getPath()).isEqualTo("/rdc-ci");
    }

    @Test
    void supportsDynamicPrefixHeaderAndIgnoresMalformedHeaderValues() throws Exception {
        var props = new PublicPathPrefixProperties();
        props.setPath("/fallback");
        props.setHeaderName("X-Forwarded-Prefix");
        var filter = new PublicPathPrefixFilter(props);

        MockHttpServletRequest reqWithHeader = requestForPublicHost();
        reqWithHeader.addHeader("X-Forwarded-Prefix", "/portal/v2/");
        MockHttpServletResponse resWithHeader = new MockHttpServletResponse();
        filter.doFilter(reqWithHeader, resWithHeader,
                (req, res) -> ((HttpServletResponse) res).sendRedirect("/home"));
        assertThat(resWithHeader.getHeader("Location")).isEqualTo("/portal/v2/home");

        MockHttpServletRequest reqMalformed = requestForPublicHost();
        reqMalformed.addHeader("X-Forwarded-Prefix", "https://evil.example/x");
        MockHttpServletResponse resMalformed = new MockHttpServletResponse();
        filter.doFilter(reqMalformed, resMalformed,
                (req, res) -> ((HttpServletResponse) res).sendRedirect("/home"));
        assertThat(resMalformed.getHeader("Location")).isEqualTo("/fallback/home");
    }

    @Test
    void normalizesAndValidatesPrefix() {
        assertThat(PublicPathPrefixFilter.normalize("rdc-ci")).isEqualTo("/rdc-ci");
        assertThat(PublicPathPrefixFilter.normalize("  /rdc-ci/ ")).isEqualTo("/rdc-ci");
        assertThat(PublicPathPrefixFilter.normalize(null)).isEmpty();
        assertThatThrownBy(() -> PublicPathPrefixFilter.normalize("https://example/rdc-ci"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> PublicPathPrefixFilter.normalize("/"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> PublicPathPrefixFilter.normalize("/a/../b"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void autoConfiguresOutsideSpringSecurityAndScopesContainerSessionCookie() throws Exception {
        contextRunner
                .withPropertyValues("flowkit.web.public-path-prefix.path=/rdc-ci")
                .run(context -> {
                    @SuppressWarnings("unchecked")
                    FilterRegistrationBean<PublicPathPrefixFilter> registration =
                            context.getBean("flowkitPublicPathPrefixFilter", FilterRegistrationBean.class);
                    assertThat(registration.getOrder()).isEqualTo(PublicPathPrefixFilter.FILTER_ORDER);
                    assertThat(registration.getOrder()).isLessThan(-100);

                    ServletContextInitializer initializer =
                            context.getBean("flowkitPublicPathPrefixSessionCookiePath", ServletContextInitializer.class);
                    ServletContext servletContext = mock(ServletContext.class);
                    SessionCookieConfig cookieConfig = mock(SessionCookieConfig.class);
                    when(servletContext.getSessionCookieConfig()).thenReturn(cookieConfig);
                    initializer.onStartup(servletContext);
                    verify(cookieConfig).setPath("/rdc-ci");
                });

        contextRunner.run(context -> {
            ServletContextInitializer initializer =
                    context.getBean("flowkitPublicPathPrefixSessionCookiePath", ServletContextInitializer.class);
            ServletContext servletContext = mock(ServletContext.class);
            initializer.onStartup(servletContext);
            verifyNoInteractions(servletContext);
        });
    }

    private static MockHttpServletResponse redirect(String location) throws ServletException, IOException {
        MockHttpServletRequest request = requestForPublicHost();
        MockHttpServletResponse response = new MockHttpServletResponse();
        new PublicPathPrefixFilter("rdc-ci").doFilter(request, response,
                (req, res) -> ((HttpServletResponse) res).sendRedirect(location));
        return response;
    }

    private static MockHttpServletRequest requestForPublicHost() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/");
        request.setScheme("http");
        request.setServerName("ci.example");
        request.setServerPort(80);
        return request;
    }
}
