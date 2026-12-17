package com.marketplace.platform.observability;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.regex.Pattern;

/**
 * PII deny-list used by tests and diagnostics (RULE-1201, AC-133, ADR-010).
 *
 * <p>Violation reports name the rule, never the offending value, so a failure cannot leak data.
 */
public final class PiiDenyList {

    private record Rule(String label, Pattern pattern) {
    }

    private static final List<Rule> RULES = List.of(
            new Rule("email", Pattern.compile("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}")),
            new Rule("bearer-token", Pattern.compile("(?i)\\bbearer\\s+[A-Za-z0-9._~+/=-]{8,}")),
            new Rule("credential-assignment", Pattern.compile(
                    "(?i)\\b(password|passwd|secret|access[_-]?token|refresh[_-]?token)\\b\\s*[=:]\\s*\\S+")),
            new Rule("phone-number", Pattern.compile("\\+\\d{1,3}[ -]?\\d{6,}")),
            new Rule("ipv4-address", Pattern.compile(
                    "\\b(?:(?:25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)\\.){3}"
                            + "(?:25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)\\b")),
            new Rule("ipv6-address", Pattern.compile(
                    "(?i)(?<![0-9a-f:])(?:[0-9a-f]{1,4}(?::[0-9a-f]{1,4}){0,6})?::"
                            + "(?:[0-9a-f]{1,4}(?::[0-9a-f]{1,4}){0,6})?(?![0-9a-f:])"
                            + "|\\b(?:[0-9a-f]{1,4}:){7}[0-9a-f]{1,4}\\b")),
            new Rule("message-body", Pattern.compile(
                    "(?i)\"(body|description|email|password|token)\"\\s*:")));

    private PiiDenyList() {
    }

    /**
     * Finds deny-list rules matched by one log line.
     *
     * @param line log line or JSON document
     * @return matched rule labels, empty when clean
     */
    public static List<String> violations(String line) {
        if (line == null || line.isEmpty()) {
            return List.of();
        }
        List<String> matches = new ArrayList<>();
        for (Rule rule : RULES) {
            if (rule.pattern().matcher(line).find()) {
                matches.add(rule.label());
            }
        }
        return List.copyOf(matches);
    }

    /**
     * Collects violations across log lines.
     *
     * @param lines log lines
     * @return matched rule labels
     */
    public static List<String> violations(Collection<String> lines) {
        List<String> matches = new ArrayList<>();
        for (String line : lines) {
            for (String violation : violations(line)) {
                if (!matches.contains(violation)) {
                    matches.add(violation);
                }
            }
        }
        return List.copyOf(matches);
    }

    /**
     * Fails when any line contains forbidden personal data.
     *
     * @param lines log lines
     * @throws IllegalStateException when a rule matches
     */
    public static void assertClean(Collection<String> lines) {
        List<String> matches = violations(lines);
        if (!matches.isEmpty()) {
            throw new IllegalStateException("PII deny-list violated: " + String.join(", ", matches));
        }
    }
}
