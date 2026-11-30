package com.presty.architecture;

import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.fail;

class DomainGraphIntegrityTest {

    private static final Path GRAPH_DIR = Path.of("docs", "domain-graph");
    private static final Path JAVA_SRC_DIR = Path.of("src", "main", "java");

    @Test
    void allDomainGraphNodesAreValidAndConnectedWithoutDrift() throws IOException {
        assertThat(GRAPH_DIR)
                .as("Domain graph directory must exist")
                .exists()
                .isDirectory();

        Map<String, Map<String, Object>> nodes = loadDomainNodes();
        assertThat(nodes).isNotEmpty();

        Set<String> allNodeIds = nodes.keySet();

        for (Map.Entry<String, Map<String, Object>> entry : nodes.entrySet()) {
            String filenameId = entry.getKey();
            Map<String, Object> frontmatter = entry.getValue();

            assertThat(frontmatter.get("id"))
                    .as("Node id must match filename for %s.md", filenameId)
                    .isEqualTo(filenameId);

            assertThat(frontmatter.get("type"))
                    .as("Node type must be 'domain' for %s.md", filenameId)
                    .isEqualTo("domain");

            String ownerPackage = (String) frontmatter.get("owner_package");
            assertThat(ownerPackage)
                    .as("owner_package must be declared for %s.md", filenameId)
                    .isNotBlank();

            Path packageDir = JAVA_SRC_DIR.resolve(ownerPackage.replace('.', '/'));
            assertThat(packageDir)
                    .as("owner_package %s must exist under src/main/java", ownerPackage)
                    .exists()
                    .isDirectory();

            List<String> invariants = asStringList(frontmatter.get("invariants"));
            assertThat(invariants)
                    .as("Node %s must declare at least one invariant", filenameId)
                    .isNotEmpty();

            List<String> connections = asStringList(frontmatter.get("connects_to"));
            for (String target : connections) {
                assertThat(target)
                        .as("Node %s must not self-reference in connects_to", filenameId)
                        .isNotEqualTo(filenameId);
                assertThat(allNodeIds)
                        .as("Broken edge in %s.md: connects_to '%s' does not exist", filenameId, target)
                        .contains(target);
            }

            List<String> codeRefs = asStringList(frontmatter.get("code_refs"));
            for (String className : codeRefs) {
                try {
                    Class.forName(className, false, getClass().getClassLoader());
                } catch (ClassNotFoundException ex) {
                    fail("Stale code_ref in %s.md: class '%s' does not exist on classpath", filenameId, className);
                }
            }
        }
    }

    private Map<String, Map<String, Object>> loadDomainNodes() throws IOException {
        Yaml yaml = new Yaml();
        Map<String, Map<String, Object>> result = new HashMap<>();

        try (Stream<Path> paths = Files.list(GRAPH_DIR)) {
            List<Path> markdownFiles = paths
                    .filter(p -> p.getFileName().toString().endsWith(".md"))
                    .filter(p -> !p.getFileName().toString().equalsIgnoreCase("README.md"))
                    .toList();

            for (Path file : markdownFiles) {
                String content = Files.readString(file);
                String frontmatterText = extractFrontmatter(file, content);
                Map<String, Object> parsed = yaml.load(frontmatterText);
                assertThat(parsed)
                        .as("Frontmatter YAML must not be empty in %s", file)
                        .isNotNull();

                String nodeId = file.getFileName().toString().replace(".md", "");
                result.put(nodeId, parsed);
            }
        }
        return result;
    }

    private String extractFrontmatter(Path file, String content) {
        if (!content.startsWith("---\n") && !content.startsWith("---\r\n")) {
            fail("Missing YAML frontmatter in %s", file);
        }
        int endIndex = content.indexOf("\n---", 3);
        if (endIndex < 0) {
            fail("Unterminated YAML frontmatter in %s", file);
        }
        return content.substring(4, endIndex);
    }

    @SuppressWarnings("unchecked")
    private List<String> asStringList(Object value) {
        if (value == null) {
            return List.of();
        }
        assertThat(value).isInstanceOf(List.class);
        return ((List<Object>) value).stream()
                .map(Object::toString)
                .toList();
    }
}
