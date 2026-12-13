package com.marketplace.platform;

import static org.assertj.core.api.Assertions.assertThat;

import com.marketplace.support.RepositoryPaths;
import java.nio.file.Path;
import javax.xml.parsers.DocumentBuilderFactory;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

@Tag("feature-001")
@DisplayName("AC-019: backend dependency vulnerability gate")
class DependencyCheckConfigurationTest {

    @Test
    @DisplayName("AC-019: OWASP dependency-check fails the verify build on CVSS >= 7")
    void dependencyCheck_isConfiguredAsVerifyGate() throws Exception {
        Document pom = DocumentBuilderFactory.newInstance().newDocumentBuilder()
                .parse(RepositoryPaths.resolve("backend/pom.xml").toFile());
        NodeList plugins = pom.getElementsByTagName("plugin");
        Element dependencyCheck = null;
        for (int i = 0; i < plugins.getLength(); i++) {
            Element plugin = (Element) plugins.item(i);
            if ("dependency-check-maven".equals(text(plugin, "artifactId"))) {
                dependencyCheck = plugin;
            }
        }

        assertThat(dependencyCheck).as("dependency-check-maven plugin").isNotNull();
        assertThat(text(dependencyCheck, "failBuildOnCVSS")).isEqualTo("7");
        assertThat(text(dependencyCheck, "failOnError")).isEqualTo("true");
        assertThat(text(dependencyCheck, "phase")).isEqualTo("verify");
        String skipTestScope = text(dependencyCheck, "skipTestScope");
        assertThat(skipTestScope == null || "false".equals(skipTestScope))
                .as("test-scope dependencies must be scanned")
                .isTrue();
        String skipProvidedScope = text(dependencyCheck, "skipProvidedScope");
        assertThat(skipProvidedScope == null || "false".equals(skipProvidedScope))
                .as("provided-scope dependencies must be scanned")
                .isTrue();
    }

    private static String text(Element element, String tagName) {
        NodeList nodes = element.getElementsByTagName(tagName);
        return nodes.getLength() == 0 ? null : nodes.item(0).getTextContent().trim();
    }

    @Test
    @DisplayName("AC-019: no suppression file waives high or critical findings")
    void noSuppressionFile_waivesFindings() {
        Path suppressions = Path.of("config/owasp-suppressions.xml");

        assertThat(RepositoryPaths.resolve("backend/pom.xml")).exists();
        assertThat(suppressions).doesNotExist();
    }
}
