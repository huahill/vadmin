package io.github.huahill.flowkit.failover.redis.spring;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.huahill.flowkit.failover.redis.SessionFailoverConfig.Mode;
import io.github.huahill.flowkit.failover.redis.SessionScope;
import io.github.huahill.flowkit.failover.redis.SessionScopeMatcher;
import io.github.huahill.flowkit.failover.redis.SessionScopeMatchers;
import jakarta.servlet.http.Cookie;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

class SessionScopeMatchersTest {

    private static final List<String> ADMIN_PATTERNS = List.of("/admin", "/admin/**");
    private static final List<String> FRONTEND_PATTERNS = List.of("/admin/projects/*/environments");

    @Test
    void matchesVaadinInitLocationToFrontendScopeInCoexistAndFrontendOnly() {
        var props = new SessionFailoverProperties();
        props.setMode(Mode.COEXIST);
        props.getAdmin().setPathPatterns(ADMIN_PATTERNS);
        props.getFrontend().setPathPatterns(FRONTEND_PATTERNS);

        SessionScopeMatcher coexistMatcher = SessionScopeMatchers.fromConfig(props, "/rdc-ci");

        var frontInit = new MockHttpServletRequest("GET", "/admin/");
        frontInit.setQueryString("v-r=init&location=projects/47341/environments");
        assertThat(coexistMatcher.match(frontInit, "/admin/"))
                .isPresent()
                .get()
                .satisfies(scope -> {
                    assertThat(scope.name()).isEqualTo("frontend");
                    assertThat(scope.cookieName()).isEqualTo("FLOWKIT_FRONT_SID");
                    assertThat(scope.allowCreate()).isTrue();
                });

        var encodedFrontInit = new MockHttpServletRequest("GET", "/admin");
        encodedFrontInit.setQueryString("v-r=init&location=projects%2F47341%2Fenvironments%3Ftab%3Dci");
        assertThat(coexistMatcher.match(encodedFrontInit, "/admin"))
                .isPresent()
                .get()
                .extracting(SessionScope::name)
                .isEqualTo("frontend");

        var adminInit = new MockHttpServletRequest("GET", "/admin/");
        adminInit.setQueryString("v-r=init&location=users");
        assertThat(coexistMatcher.match(adminInit, "/admin/"))
                .isPresent()
                .get()
                .extracting(SessionScope::name)
                .isEqualTo("admin");

        // FRONTEND_ONLY mode matches frontend v-r=init and leaves admin v-r=init untouched
        props.setMode(Mode.FRONTEND_ONLY);
        SessionScopeMatcher frontendOnlyMatcher = SessionScopeMatchers.fromConfig(props, "/rdc-ci");

        assertThat(frontendOnlyMatcher.match(frontInit, "/admin/"))
                .isPresent()
                .get()
                .satisfies(scope -> {
                    assertThat(scope.name()).isEqualTo("frontend");
                    assertThat(scope.allowCreate()).isTrue();
                });
        assertThat(frontendOnlyMatcher.match(adminInit, "/admin/")).isEmpty();
    }

    @Test
    void stripsPublicPathPrefixFromRefererWhenDisambiguatingSharedRootCallbacks() {
        var props = new SessionFailoverProperties();
        props.setMode(Mode.COEXIST);
        props.getAdmin().setPathPatterns(ADMIN_PATTERNS);
        props.getFrontend().setPathPatterns(FRONTEND_PATTERNS);
        SessionScopeMatcher matcher = SessionScopeMatchers.fromConfig(props, "/rdc-ci/");

        Cookie[] bothCookies = {
                new Cookie("FLOWKIT_ADMIN_SID", "fka.admin-1"),
                new Cookie("FLOWKIT_FRONT_SID", "fkf.front-1")
        };

        var adminUidl = new MockHttpServletRequest("POST", "/admin/");
        adminUidl.setQueryString("v-r=uidl&v-uiId=0");
        adminUidl.addHeader("Referer", "https://devcloud.example/rdc-ci/admin/users");
        adminUidl.setCookies(bothCookies);
        assertThat(matcher.match(adminUidl, "/admin/"))
                .isPresent()
                .get()
                .satisfies(scope -> {
                    assertThat(scope.name()).isEqualTo("admin");
                    assertThat(scope.allowCreate()).isFalse();
                });

        var frontUidl = new MockHttpServletRequest("POST", "/admin/");
        frontUidl.setQueryString("v-r=uidl&v-uiId=1");
        frontUidl.addHeader("Referer", "https://devcloud.example/rdc-ci/admin/projects/47341/environments");
        frontUidl.setCookies(bothCookies);
        assertThat(matcher.match(frontUidl, "/admin/"))
                .isPresent()
                .get()
                .satisfies(scope -> {
                    assertThat(scope.name()).isEqualTo("frontend");
                    assertThat(scope.allowCreate()).isFalse();
                });

        // FRONTEND_ONLY mode ignores admin UIDL callbacks whose stripped Referer is /admin/users
        props.setMode(Mode.FRONTEND_ONLY);
        SessionScopeMatcher frontOnly = SessionScopeMatchers.fromConfig(props, "/rdc-ci");
        assertThat(frontOnly.match(adminUidl, "/admin/")).isEmpty();
        assertThat(frontOnly.match(frontUidl, "/admin/"))
                .isPresent()
                .get()
                .extracting(SessionScope::name)
                .isEqualTo("frontend");
    }

    @Test
    void disambiguatesNoRefererEmbeddedFrontendCallbacksWhenBothCookiesExist() {
        var props = new SessionFailoverProperties();
        props.setMode(Mode.COEXIST);
        props.getAdmin().setPathPatterns(ADMIN_PATTERNS);
        props.getFrontend().setPathPatterns(FRONTEND_PATTERNS);
        SessionScopeMatcher preferFrontend = SessionScopeMatchers.fromConfig(props, "/rdc-ci");

        Cookie adminCookie = new Cookie("FLOWKIT_ADMIN_SID", "fka.admin-1");
        Cookie frontCookie = new Cookie("FLOWKIT_FRONT_SID", "fkf.front-1");

        // No Referer (referrerpolicy="no-referrer" embedded iframe) with BOTH cookies -> frontendScope
        var noRefererBoth = new MockHttpServletRequest("POST", "/admin/");
        noRefererBoth.setQueryString("v-r=uidl&v-uiId=2");
        noRefererBoth.setCookies(adminCookie, frontCookie);
        assertThat(preferFrontend.match(noRefererBoth, "/admin/"))
                .isPresent()
                .get()
                .satisfies(scope -> {
                    assertThat(scope.name()).isEqualTo("frontend");
                    assertThat(scope.allowCreate()).isFalse();
                });

        // No Referer with ONLY admin cookie -> adminScope
        var noRefererAdminOnly = new MockHttpServletRequest("POST", "/admin/");
        noRefererAdminOnly.setQueryString("v-r=heartbeat&v-uiId=0");
        noRefererAdminOnly.setCookies(adminCookie);
        assertThat(preferFrontend.match(noRefererAdminOnly, "/admin/"))
                .isPresent()
                .get()
                .extracting(SessionScope::name)
                .isEqualTo("admin");

        // No Referer with ONLY frontend cookie -> frontendScope
        var noRefererFrontOnly = new MockHttpServletRequest("POST", "/admin/");
        noRefererFrontOnly.setQueryString("v-r=push&v-uiId=1");
        noRefererFrontOnly.setCookies(frontCookie);
        assertThat(preferFrontend.match(noRefererFrontOnly, "/admin/"))
                .isPresent()
                .get()
                .extracting(SessionScope::name)
                .isEqualTo("frontend");

        // Policy toggle off -> falls back to adminScope when both cookies present and no Referer
        props.setPreferFrontendOnNoRefererCallback(false);
        SessionScopeMatcher preferAdmin = SessionScopeMatchers.fromConfig(props, "/rdc-ci");
        assertThat(preferAdmin.match(noRefererBoth, "/admin/"))
                .isPresent()
                .get()
                .extracting(SessionScope::name)
                .isEqualTo("admin");
    }

    @Test
    void ignoresLocationTraversalInVaadinInitRequest() {
        var req = new MockHttpServletRequest("GET", "/admin/");
        req.setQueryString("v-r=init&location=../../etc/passwd");
        assertThat(SessionScopeMatchers.resolveEffectivePath(req, "/admin/")).isEqualTo("/admin/");
    }
}
