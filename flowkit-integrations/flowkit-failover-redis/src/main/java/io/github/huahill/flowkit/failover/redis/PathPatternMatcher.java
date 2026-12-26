package io.github.huahill.flowkit.failover.redis;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Lightweight, dependency-free Ant-style URL path matcher supporting exact segments, {@code ?},
 * single-segment {@code *}, multi-segment {@code **}, and specificity ordering.
 */
final class PathPatternMatcher {

    private PathPatternMatcher() {
    }

    static boolean match(String pattern, String path) {
        if (pattern == null || path == null || pattern.isEmpty()) {
            return false;
        }
        if (pattern.equals(path)) {
            return true;
        }
        if ("/**".equals(pattern)) {
            return path.startsWith("/");
        }
        boolean patternStartsWithSlash = pattern.startsWith("/");
        boolean pathStartsWithSlash = path.startsWith("/");
        if (patternStartsWithSlash != pathStartsWithSlash) {
            return false;
        }
        boolean patternEndsWithSlash = pattern.endsWith("/") && !pattern.equals("/");
        boolean pathEndsWithSlash = path.endsWith("/") && !path.equals("/");
        boolean patternEndsWithDoubleWildcard = pattern.endsWith("/**") || "**".equals(pattern);
        if (!patternEndsWithDoubleWildcard && patternEndsWithSlash != pathEndsWithSlash) {
            return false;
        }
        List<String> patSegs = splitSegments(pattern);
        List<String> pathSegs = splitSegments(path);
        return matchSegments(patSegs, 0, pathSegs, 0);
    }

    static Comparator<String> patternComparator(String path) {
        return (a, b) -> compareSpecificity(path, a, b);
    }

    static int compareSpecificity(String path, String a, String b) {
        if (a.equals(b)) {
            return 0;
        }
        boolean aExact = a.equals(path);
        boolean bExact = b.equals(path);
        if (aExact != bExact) {
            return aExact ? -1 : 1;
        }
        boolean aCatchAll = "/**".equals(a);
        boolean bCatchAll = "/**".equals(b);
        if (aCatchAll != bCatchAll) {
            return aCatchAll ? 1 : -1;
        }
        int cmp = Integer.compare(countDoubleWildcards(a), countDoubleWildcards(b));
        if (cmp != 0) {
            return cmp;
        }
        cmp = Integer.compare(countSingleWildcards(a), countSingleWildcards(b));
        if (cmp != 0) {
            return cmp;
        }
        cmp = Integer.compare(b.length(), a.length());
        if (cmp != 0) {
            return cmp;
        }
        return a.compareTo(b);
    }

    private static boolean matchSegments(List<String> pat, int pi, List<String> path, int si) {
        while (pi < pat.size() && si < path.size()) {
            String p = pat.get(pi);
            if ("**".equals(p)) {
                while (pi + 1 < pat.size() && "**".equals(pat.get(pi + 1))) {
                    pi++;
                }
                if (pi == pat.size() - 1) {
                    return true;
                }
                for (int nextSi = si; nextSi <= path.size(); nextSi++) {
                    if (matchSegments(pat, pi + 1, path, nextSi)) {
                        return true;
                    }
                }
                return false;
            }
            if (!matchSegment(p, path.get(si))) {
                return false;
            }
            pi++;
            si++;
        }
        while (pi < pat.size() && "**".equals(pat.get(pi))) {
            pi++;
        }
        return pi == pat.size() && si == path.size();
    }

    private static boolean matchSegment(String pattern, String value) {
        if ("*".equals(pattern)) {
            return true;
        }
        int pi = 0;
        int vi = 0;
        int starIdx = -1;
        int matchIdx = 0;
        while (vi < value.length()) {
            if (pi < pattern.length() && (pattern.charAt(pi) == '?' || pattern.charAt(pi) == value.charAt(vi))) {
                pi++;
                vi++;
            } else if (pi < pattern.length() && pattern.charAt(pi) == '*') {
                starIdx = pi++;
                matchIdx = vi;
            } else if (starIdx != -1) {
                pi = starIdx + 1;
                vi = ++matchIdx;
            } else {
                return false;
            }
        }
        while (pi < pattern.length() && pattern.charAt(pi) == '*') {
            pi++;
        }
        return pi == pattern.length();
    }

    private static List<String> splitSegments(String raw) {
        List<String> result = new ArrayList<>();
        int start = 0;
        int len = raw.length();
        while (start < len) {
            while (start < len && raw.charAt(start) == '/') {
                start++;
            }
            if (start >= len) {
                break;
            }
            int end = raw.indexOf('/', start);
            if (end < 0) {
                end = len;
            }
            result.add(raw.substring(start, end));
            start = end + 1;
        }
        return result;
    }

    private static int countDoubleWildcards(String pattern) {
        int count = 0;
        for (String seg : splitSegments(pattern)) {
            if ("**".equals(seg)) {
                count++;
            }
        }
        return count;
    }

    private static int countSingleWildcards(String pattern) {
        int count = 0;
        for (String seg : splitSegments(pattern)) {
            if ("**".equals(seg)) {
                continue;
            }
            for (int i = 0; i < seg.length(); i++) {
                char c = seg.charAt(i);
                if (c == '*' || c == '?') {
                    count++;
                }
            }
        }
        return count;
    }
}
