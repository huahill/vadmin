package io.github.huahill.flowkit.failover.redis.spring;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.huahill.flowkit.failover.redis.FencedRedisSessionRepository;
import io.github.huahill.flowkit.failover.redis.FlowSessionFailoverFilter;
import io.github.huahill.flowkit.failover.redis.SessionFailoverConfig.Mode;
import io.github.huahill.flowkit.failover.redis.SessionScopeMatchers;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockServletContext;

class FlowSessionFailoverFilterTest {
    private LocalRedisTestServer redisServer;
    private LettuceConnectionFactory connectionFactory;
    private FencedRedisSessionRepository repoNodeA;
    private FencedRedisSessionRepository repoNodeB;
    private FencedRedisSessionRepository repoNodeCV2;

    @BeforeEach
    void setUp() throws Exception {
        redisServer = LocalRedisTestServer.startOrSkip();
        connectionFactory = redisServer.newConnectionFactory(Duration.ofSeconds(1));
        var redisClient = new SpringDataRedisSessionStoreClient(connectionFactory);
        repoNodeA = new FencedRedisSessionRepository(redisClient, baseProperties("v1"));
        repoNodeB = new FencedRedisSessionRepository(redisClient, baseProperties("v1"));
        repoNodeCV2 = new FencedRedisSessionRepository(redisClient, baseProperties("v2"));
    }

    @AfterEach
    void tearDown() {
        if (repoNodeA != null) repoNodeA.close();
        if (repoNodeB != null) repoNodeB.close();
        if (repoNodeCV2 != null) repoNodeCV2.close();
        if (connectionFactory != null) connectionFactory.destroy();
        if (redisServer != null) redisServer.close();
    }

    private static SessionFailoverProperties baseProperties(String version) {
        var p = new SessionFailoverProperties();
        p.setEnabled(true);
        p.setVersion(version);
        p.setKeyPrefix("test:flowkit:filter:");
        p.setSessionTtl(Duration.ofMinutes(10));
        p.setLeaseDuration(Duration.ofMillis(400));
        p.setLeaseRenewInterval(Duration.ofMillis(120));
        p.setLockAcquireTimeout(Duration.ofMillis(200));
        p.setLockRetryDelay(Duration.ofMillis(20));
        p.setBypassPaths(List.of("/api/**"));
        return p;
    }

    private FlowSessionFailoverFilter newFilter(SessionFailoverProperties props, FencedRedisSessionRepository repo) {
        return newFilter(props, repo, "");
    }

    private FlowSessionFailoverFilter newFilter(SessionFailoverProperties props,
                                                FencedRedisSessionRepository repo,
                                                String publicPathPrefix) {
        var filter = new FlowSessionFailoverFilter(
                props, repo, SessionScopeMatchers.fromConfig(props, publicPathPrefix));
        filter.setServletContext(new MockServletContext());
        return filter;
    }

    @Test
    void ignoresForeignJSessionIdAndReissuesCleanDedicatedRedisCookiesInAllAndCoexistModes() throws Exception {
        // 1. ALL mode defaults to FLOWKIT_SID and ignores unrelated JSESSIONID=NATIVE123 from same-domain services
        var allProps = baseProperties("v1");
        allProps.setMode(Mode.ALL);
        var allNodeA = newFilter(allProps, repoNodeA);
        var allNodeB = newFilter(allProps, repoNodeB);

        var allReqA = new MockHttpServletRequest("GET", "/projects/42");
        allReqA.setCookies(
                new Cookie("JSESSIONID", "NATIVE123"),
                new Cookie("FLOWKIT_SID", "STALE_CORRUPT_COOKIE"));
        var allResA = new MockHttpServletResponse();
        allNodeA.doFilter(allReqA, allResA, (req, res) -> {
            ((HttpServletRequest) req).getSession(true).setAttribute("view", "projects-42");
            res.getWriter().write("all-a");
        });
        assertThat(allResA.getHeader("Set-Cookie")).startsWith("FLOWKIT_SID=fk.");
        String allSid = extractCookieValue(allResA.getHeader("Set-Cookie"));

        var allReqB = new MockHttpServletRequest("POST", "/");
        allReqB.setQueryString("v-r=uidl&v-uiId=0");
        allReqB.setCookies(new Cookie("JSESSIONID", "NATIVE123"), new Cookie("FLOWKIT_SID", allSid));
        var allResB = new MockHttpServletResponse();
        var seenAllB = new AtomicReference<Object>();
        allNodeB.doFilter(allReqB, allResB, (req, res) -> {
            HttpSession s = ((HttpServletRequest) req).getSession(false);
            seenAllB.set(s == null ? null : s.getAttribute("view"));
        });
        assertThat(seenAllB.get()).isEqualTo("projects-42");

        // 2. Shared /admin/ servlet root + /rdc-ci gateway prefix + foreign JSESSIONID + no-referrer embedded frontend
        var coexistProps = baseProperties("v1");
        coexistProps.setMode(Mode.COEXIST);
        coexistProps.getAdmin().setPathPatterns(List.of("/admin", "/admin/**"));
        coexistProps.getFrontend().setPathPatterns(List.of("/admin/projects/*/environments"));
        var nodeA = newFilter(coexistProps, repoNodeA, "/rdc-ci");
        var nodeB = newFilter(coexistProps, repoNodeB, "/rdc-ci");

        // Admin opens /admin/users while browser already carries foreign JSESSIONID=NATIVE123
        var adminReq = new MockHttpServletRequest("GET", "/admin/users");
        adminReq.setCookies(new Cookie("JSESSIONID", "NATIVE123"));
        var adminRes = new MockHttpServletResponse();
        nodeA.doFilter(adminReq, adminRes,
                (req, res) -> ((HttpServletRequest) req).getSession(true).setAttribute("principal", "admin"));
        assertThat(adminRes.getHeader("Set-Cookie")).startsWith("FLOWKIT_ADMIN_SID=fka.");
        String adminSid = extractCookieValue(adminRes.getHeader("Set-Cookie"));

        // Frontend boots via Vaadin 25 GET /admin/?v-r=init&location=projects/47341/environments with foreign JSESSIONID + admin cookie
        var frontInitReq = new MockHttpServletRequest("GET", "/admin/");
        frontInitReq.setQueryString("v-r=init&location=projects/47341/environments");
        frontInitReq.setCookies(
                new Cookie("JSESSIONID", "NATIVE123"),
                new Cookie("FLOWKIT_ADMIN_SID", adminSid),
                new Cookie("FLOWKIT_FRONT_SID", "LEGACY_NON_PREFIXED"));
        var frontInitRes = new MockHttpServletResponse();
        nodeA.doFilter(frontInitReq, frontInitRes, (req, res) -> {
            HttpSession s = ((HttpServletRequest) req).getSession(true);
            assertThat(s.getAttribute("principal")).isNull();
            s.setAttribute("projectId", "47341");
        });
        assertThat(frontInitRes.getHeader("Set-Cookie")).startsWith("FLOWKIT_FRONT_SID=fkf.");
        String frontSid = extractCookieValue(frontInitRes.getHeader("Set-Cookie"));

        Cookie[] browserJar = {
                new Cookie("JSESSIONID", "NATIVE123"),
                new Cookie("FLOWKIT_ADMIN_SID", adminSid),
                new Cookie("FLOWKIT_FRONT_SID", frontSid)
        };

        // Admin UIDL callback on Node B with /rdc-ci-prefixed Referer resolves to Admin session
        var adminUidlB = new MockHttpServletRequest("POST", "/admin/");
        adminUidlB.setQueryString("v-r=uidl&v-uiId=0");
        adminUidlB.addHeader("Referer", "https://devcloud.example/rdc-ci/admin/users");
        adminUidlB.setCookies(browserJar);
        var adminSeenB = new AtomicReference<Object>();
        nodeB.doFilter(adminUidlB, new MockHttpServletResponse(), (req, res) -> {
            HttpSession s = ((HttpServletRequest) req).getSession(false);
            adminSeenB.set(s == null ? null : s.getAttribute("principal"));
        });
        assertThat(adminSeenB.get()).isEqualTo("admin");

        // Embedded no-referrer Frontend UIDL callback on Node B (NO Referer, carries BOTH cookies + foreign JSESSIONID) resolves to Frontend session!
        var noRefFrontUidlB = new MockHttpServletRequest("POST", "/admin/");
        noRefFrontUidlB.setQueryString("v-r=uidl&v-uiId=1");
        noRefFrontUidlB.setCookies(browserJar);
        var frontSeenB = new AtomicReference<Object>();
        nodeB.doFilter(noRefFrontUidlB, new MockHttpServletResponse(), (req, res) -> {
            HttpSession s = ((HttpServletRequest) req).getSession(false);
            frontSeenB.set(s == null ? null : s.getAttribute("projectId"));
        });
        assertThat(frontSeenB.get()).isEqualTo("47341");
    }

    @Test
    void persistsCoexistingAdminAndFrontendSessionsWithCompleteCookieAndNamespaceIsolation() throws Exception {
        var props = baseProperties("v1");
        props.setMode(Mode.COEXIST);
        props.getAdmin().setPathPatterns(List.of("/admin", "/admin/**"));
        props.getFrontend().setPathPatterns(List.of("/portal", "/portal/**"));

        var nodeA = newFilter(props, repoNodeA);
        var nodeB = newFilter(props, repoNodeB);

        // 1. User opens Admin on Node A -> receives FLOWKIT_ADMIN_SID=fka.<uuid>
        var adminReqA = new MockHttpServletRequest("GET", "/admin/users");
        var adminResA = new MockHttpServletResponse();
        nodeA.doFilter(adminReqA, adminResA, (req, res) -> {
            ((HttpServletRequest) req).getSession(true).setAttribute("role", "administrator");
            res.getWriter().write("admin-a");
        });
        String adminSetCookie = adminResA.getHeader("Set-Cookie");
        assertThat(adminSetCookie).startsWith("FLOWKIT_ADMIN_SID=fka.");
        String adminSid = extractCookieValue(adminSetCookie);

        // 2. Same browser opens Frontend on Node A (carrying admin cookie!) -> receives isolated FLOWKIT_FRONT_SID=fkf.<uuid>
        var frontReqA = new MockHttpServletRequest("GET", "/portal/environments");
        frontReqA.setCookies(new Cookie("FLOWKIT_ADMIN_SID", adminSid));
        var frontResA = new MockHttpServletResponse();
        nodeA.doFilter(frontReqA, frontResA, (req, res) -> {
            HttpSession session = ((HttpServletRequest) req).getSession(true);
            assertThat(session.getAttribute("role")).isNull();
            session.setAttribute("workspace", "project-42");
            res.getWriter().write("front-a");
        });
        String frontSetCookie = frontResA.getHeader("Set-Cookie");
        assertThat(frontSetCookie).startsWith("FLOWKIT_FRONT_SID=fkf.");
        String frontSid = extractCookieValue(frontSetCookie);

        // 3. Same browser sends UIDL POSTs to Node B carrying BOTH cookies, disambiguated by Referer
        Cookie[] bothCookies = {
                new Cookie("FLOWKIT_ADMIN_SID", adminSid),
                new Cookie("FLOWKIT_FRONT_SID", frontSid)
        };

        var adminUidlB = new MockHttpServletRequest("POST", "/");
        adminUidlB.setQueryString("v-r=uidl&v-uiId=0");
        adminUidlB.addHeader("Referer", "https://app.example/admin/users");
        adminUidlB.setCookies(bothCookies);
        var adminUidlResB = new MockHttpServletResponse();
        var seenAdmin = new AtomicReference<Object>();
        nodeB.doFilter(adminUidlB, adminUidlResB, (req, res) -> {
            HttpSession s = ((HttpServletRequest) req).getSession(false);
            seenAdmin.set(s == null ? null : s.getAttribute("role"));
            assertThat(s.getAttribute("workspace")).isNull();
        });
        assertThat(seenAdmin.get()).isEqualTo("administrator");

        var frontUidlB = new MockHttpServletRequest("POST", "/");
        frontUidlB.setQueryString("v-r=uidl&v-uiId=1");
        frontUidlB.addHeader("Referer", "https://app.example/portal/environments");
        frontUidlB.setCookies(bothCookies);
        var frontUidlResB = new MockHttpServletResponse();
        var seenFront = new AtomicReference<Object>();
        nodeB.doFilter(frontUidlB, frontUidlResB, (req, res) -> {
            HttpSession s = ((HttpServletRequest) req).getSession(false);
            seenFront.set(s == null ? null : s.getAttribute("workspace"));
            assertThat(s.getAttribute("role")).isNull();
        });
        assertThat(seenFront.get()).isEqualTo("project-42");

        // 4. Invalidating Admin session deletes Admin from Redis and expires FLOWKIT_ADMIN_SID without affecting Frontend!
        var adminLogout = new MockHttpServletRequest("POST", "/admin/logout");
        adminLogout.setCookies(bothCookies);
        var adminLogoutRes = new MockHttpServletResponse();
        nodeB.doFilter(adminLogout, adminLogoutRes, (req, res) -> ((HttpServletRequest) req).getSession(false).invalidate());
        assertThat(adminLogoutRes.getHeader("Set-Cookie")).contains("FLOWKIT_ADMIN_SID=;", "Max-Age=0");

        var frontStillAlive = new MockHttpServletRequest("GET", "/portal/environments");
        frontStillAlive.setCookies(bothCookies);
        var frontStillAliveRes = new MockHttpServletResponse();
        var aliveValue = new AtomicReference<Object>();
        nodeA.doFilter(frontStillAlive, frontStillAliveRes, (req, res) -> {
            HttpSession s = ((HttpServletRequest) req).getSession(false);
            aliveValue.set(s == null ? null : s.getAttribute("workspace"));
        });
        assertThat(aliveValue.get()).isEqualTo("project-42");
    }

    @Test
    void bypassesStaticAssetsNativeSessionsAndHandlesVersionMismatchAndOutage() throws Exception {
        var propsV1 = baseProperties("v1");
        propsV1.setMode(Mode.FRONTEND_ONLY);
        propsV1.getFrontend().setCookieName("JSESSIONID");
        propsV1.getFrontend().setSessionIdPrefix("fkf.");
        propsV1.getFrontend().setPathPatterns(List.of("/app/**"));

        var propsV2 = baseProperties("v2");
        propsV2.setMode(Mode.FRONTEND_ONLY);
        propsV2.getFrontend().setCookieName("JSESSIONID");
        propsV2.getFrontend().setSessionIdPrefix("fkf.");
        propsV2.getFrontend().setPathPatterns(List.of("/app/**"));

        var nodeA = newFilter(propsV1, repoNodeA);
        var nodeCV2 = newFilter(propsV2, repoNodeCV2);

        // Create frontend failover session on Node A
        var reqA = new MockHttpServletRequest("GET", "/app/projects");
        var resA = new MockHttpServletResponse();
        nodeA.doFilter(reqA, resA, (req, res) -> ((HttpServletRequest) req).getSession(true).setAttribute("k", "v"));
        String sid = extractCookieValue(resA.getHeader("Set-Cookie"));
        assertThat(sid).startsWith("fkf.");

        // Cross-version Node C (v2) returns null session cleanly instead of 500
        var reqC = new MockHttpServletRequest("POST", "/");
        reqC.setQueryString("v-r=uidl");
        reqC.setCookies(new Cookie("JSESSIONID", sid));
        var resC = new MockHttpServletResponse();
        var seenOnC = new AtomicReference<Object>("sentinel");
        nodeCV2.doFilter(reqC, resC, (req, res) -> seenOnC.set(((HttpServletRequest) req).getSession(false)));
        assertThat(resC.getStatus()).isEqualTo(200);
        assertThat(seenOnC.get()).isNull();

        // Stop Redis -> native admin sessions, /api/**, and Vaadin static assets still bypass cleanly!
        redisServer.stopNow();
        var nativeAdmin = new MockHttpServletRequest("GET", "/admin/users");
        nativeAdmin.setCookies(new Cookie("JSESSIONID", "NATIVEADMIN123"));
        var nativeAdminRes = new MockHttpServletResponse();
        nodeA.doFilter(nativeAdmin, nativeAdminRes, (req, res) -> res.getWriter().write("native-ok"));
        assertThat(nativeAdminRes.getStatus()).isEqualTo(200);
        assertThat(nativeAdminRes.getContentAsString()).isEqualTo("native-ok");

        for (String staticPath : new String[]{
                "/VAADIN/build/index.js",
                "/admin/VAADIN/build/index.js",
                "/aura/aura.css",
                "/actuator/health",
                "/api/v1/ping",
                "/favicon.ico"}) {
            var assetReq = new MockHttpServletRequest("GET", staticPath);
            assetReq.setCookies(new Cookie("JSESSIONID", sid));
            var assetRes = new MockHttpServletResponse();
            nodeA.doFilter(assetReq, assetRes, (req, res) -> res.getWriter().write("ok"));
            assertThat(assetRes.getStatus()).as(staticPath).isEqualTo(200);
        }

        // Failover path with Redis down returns 503 directly without redirect
        var downReq = new MockHttpServletRequest("GET", "/app/projects");
        var downRes = new MockHttpServletResponse();
        nodeA.doFilter(downReq, downRes, (req, res) -> res.getWriter().write("should-not-run"));
        assertThat(downRes.getStatus()).isEqualTo(503);
        assertThat(downRes.getHeader("Location")).isNull();
    }

    @Test
    void supportsAdminOnlyModeAndReturns503OnLeaseTimeout() throws Exception {
        var props = baseProperties("v1");
        props.setMode(Mode.ADMIN_ONLY);
        props.getAdmin().setPathPatterns(List.of("/admin/**"));

        var nodeA = newFilter(props, repoNodeA);
        var nodeB = newFilter(props, repoNodeB);

        var adminReq = new MockHttpServletRequest("GET", "/admin/roles");
        var adminRes = new MockHttpServletResponse();
        nodeA.doFilter(adminReq, adminRes, (req, res) -> ((HttpServletRequest) req).getSession(true).setAttribute("u", "root"));
        String adminSid = extractCookieValue(adminRes.getHeader("Set-Cookie"));
        assertThat(adminSid).startsWith("fka.");

        var held = repoNodeA.acquireLease("admin:", adminSid);
        try {
            var concurrentReq = new MockHttpServletRequest("GET", "/admin/roles");
            concurrentReq.setCookies(new Cookie("FLOWKIT_ADMIN_SID", adminSid));
            var concurrentRes = new MockHttpServletResponse();
            nodeB.doFilter(concurrentReq, concurrentRes, (req, res) -> res.getWriter().write("blocked"));
            assertThat(concurrentRes.getStatus()).isEqualTo(503);
        } finally {
            repoNodeA.releaseOnly(held);
        }
    }

    @Test
    void preservesOauth2AuthorizationRequestAcrossReplicasInCoexistMode() throws Exception {
        var props = baseProperties("v1");
        props.setMode(Mode.COEXIST);
        props.getFrontend().setPathPatterns(List.of("/admin/projects/*/environments"));

        var nodeA = newFilter(props, repoNodeA, "/rdc-ci");
        var nodeB = newFilter(props, repoNodeB, "/rdc-ci");

        // Step 1: Node A initiates OIDC login at /oauth2/authorization/identity -> stored in admin Redis scope
        var startReq = new MockHttpServletRequest("GET", "/oauth2/authorization/identity");
        var startRes = new MockHttpServletResponse();
        nodeA.doFilter(startReq, startRes, (req, res) ->
                ((HttpServletRequest) req).getSession(true).setAttribute("OAUTH2_STATE", "state-123"));
        assertThat(startRes.getHeader("Set-Cookie")).startsWith("FLOWKIT_ADMIN_SID=fka.");
        String adminSid = extractCookieValue(startRes.getHeader("Set-Cookie"));

        // Step 2: Callback /login/oauth2/code/identity hits Node B -> reads state and saves authenticated principal
        var callbackReq = new MockHttpServletRequest("GET", "/login/oauth2/code/identity");
        callbackReq.setCookies(new Cookie("FLOWKIT_ADMIN_SID", adminSid));
        var callbackRes = new MockHttpServletResponse();
        var callbackSeenState = new AtomicReference<Object>();
        nodeB.doFilter(callbackReq, callbackRes, (req, res) -> {
            HttpSession session = ((HttpServletRequest) req).getSession(false);
            callbackSeenState.set(session == null ? null : session.getAttribute("OAUTH2_STATE"));
            if (session != null) {
                session.removeAttribute("OAUTH2_STATE");
                session.setAttribute("SPRING_SECURITY_CONTEXT", "authenticated-admin");
            }
        });
        assertThat(callbackSeenState.get()).isEqualTo("state-123");

        // Step 3: Subsequent /admin/ request on Node A sees authenticated context while frontend cookie stays isolated
        var adminReq = new MockHttpServletRequest("GET", "/admin/");
        adminReq.setCookies(
                new Cookie("FLOWKIT_ADMIN_SID", adminSid),
                new Cookie("FLOWKIT_FRONT_SID", "fkf.frontend-tab"));
        var adminRes = new MockHttpServletResponse();
        var adminSeenAuth = new AtomicReference<Object>();
        nodeA.doFilter(adminReq, adminRes, (req, res) -> {
            HttpSession session = ((HttpServletRequest) req).getSession(false);
            adminSeenAuth.set(session == null ? null : session.getAttribute("SPRING_SECURITY_CONTEXT"));
        });
        assertThat(adminSeenAuth.get()).isEqualTo("authenticated-admin");
    }

    private static String extractCookieValue(String setCookieHeader) {
        int eq = setCookieHeader.indexOf('=');
        int semi = setCookieHeader.indexOf(';', eq);
        return semi < 0 ? setCookieHeader.substring(eq + 1) : setCookieHeader.substring(eq + 1, semi);
    }
}
