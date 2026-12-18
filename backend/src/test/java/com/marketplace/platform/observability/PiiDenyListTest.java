package com.marketplace.platform.observability;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("feature-012")
@DisplayName("FEAT-012: PII deny-list (AC-133, RULE-1201)")
class PiiDenyListTest {

    @Test
    @DisplayName("normal structured request log lines pass the deny-list")
    void cleanStructuredLogPasses() {
        List<String> lines = List.of(
                "{\"message\":\"request completed\",\"correlationId\":\"corr-1\",\"route\":\"/api/v1/categories\","
                        + "\"method\":\"GET\",\"status\":200,\"durationMs\":12}");
        assertThat(PiiDenyList.violations(lines)).isEmpty();
        PiiDenyList.assertClean(lines);
    }

    @Test
    @DisplayName("emails, bearer tokens, credentials, phone numbers and bodies fail without leaking values")
    void forbiddenValuesFailWithoutEchoingThem() {
        List<String> lines = List.of(
                "contact jane@example.com",
                "Authorization: Bearer abcdefghijklmnop",
                "password=super-secret",
                "phone +4915112345678",
                "{\"body\":\"a private message\"}");

        assertThat(PiiDenyList.violations(lines))
                .contains("email", "bearer-token", "credential-assignment", "phone-number", "message-body");
        assertThatThrownBy(() -> PiiDenyList.assertClean(lines))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("PII deny-list violated")
                .hasMessageNotContaining("jane@example.com")
                .hasMessageNotContaining("super-secret");
    }

    @Test
    @DisplayName("IPv4 and IPv6 addresses fail without leaking the value")
    void ipAddressesFailWithoutEchoingThem() {
        List<String> lines = List.of(
                "client 192.168.10.24",
                "peer 2001:db8::1");

        assertThat(PiiDenyList.violations(lines)).contains("ipv4-address", "ipv6-address");
        assertThatThrownBy(() -> PiiDenyList.assertClean(lines))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("ipv4-address")
                .hasMessageContaining("ipv6-address")
                .hasMessageNotContaining("192.168.10.24")
                .hasMessageNotContaining("2001:db8::1");
    }

    @Test
    @DisplayName("times and dotted versions are not mistaken for IP addresses")
    void nonAddressColonAndDotValuesPass() {
        assertThat(PiiDenyList.violations(List.of(
                "started at 12:34:56",
                "version 4.2.0"))).isEmpty();
    }
}
