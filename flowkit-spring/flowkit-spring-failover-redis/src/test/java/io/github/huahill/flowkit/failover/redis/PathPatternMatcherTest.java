package io.github.huahill.flowkit.failover.redis;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class PathPatternMatcherTest {

    @Test
    void matchesExactSingleAndMultiSegmentPatterns() {
        assertThat(PathPatternMatcher.match("/admin", "/admin")).isTrue();
        assertThat(PathPatternMatcher.match("/admin", "/admin/")).isFalse();
        assertThat(PathPatternMatcher.match("/admin/**", "/admin")).isTrue();
        assertThat(PathPatternMatcher.match("/admin/**", "/admin/")).isTrue();
        assertThat(PathPatternMatcher.match("/admin/**", "/admin/users/123")).isTrue();
        assertThat(PathPatternMatcher.match("/admin/projects/*/environments", "/admin/projects/47341/environments")).isTrue();
        assertThat(PathPatternMatcher.match("/admin/projects/*/environments", "/admin/projects/47341/environments/")).isFalse();
        assertThat(PathPatternMatcher.match("/admin/projects/*/environments", "/admin/projects/47341/a/environments")).isFalse();
        assertThat(PathPatternMatcher.match("/api/v?/items", "/api/v1/items")).isTrue();
        assertThat(PathPatternMatcher.match("/api/v?/items", "/api/v12/items")).isFalse();
        assertThat(PathPatternMatcher.match("/a/**/b", "/a/b")).isTrue();
        assertThat(PathPatternMatcher.match("/a/**/b", "/a/x/y/b")).isTrue();
        assertThat(PathPatternMatcher.match("/**", "/anything/here")).isTrue();
    }

    @Test
    void ordersMoreSpecificPatternsAheadOfBroaderWildcards() {
        String path = "/admin/projects/47341/environments";
        assertThat(PathPatternMatcher.compareSpecificity(
                path, "/admin/projects/*/environments", "/admin/**")).isNegative();
        assertThat(PathPatternMatcher.compareSpecificity(
                path, "/admin/projects/47341/environments", "/admin/projects/*/environments")).isNegative();
        assertThat(PathPatternMatcher.compareSpecificity(
                path, "/admin/**", "/**")).isNegative();
    }
}
