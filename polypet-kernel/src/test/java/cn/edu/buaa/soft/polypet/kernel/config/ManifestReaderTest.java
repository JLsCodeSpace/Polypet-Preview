package cn.edu.buaa.soft.polypet.kernel.config;

import cn.edu.buaa.soft.polypet.api.service.loader.PackageCategory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ManifestReaderTest {

    private static final String MANIFEST = """
            {
              "apiVersion": 1,
              "package": "tools",
              "version": "0.1.0",
              "name": {"zh-CN": "工具"},
              "plugins": [
                {"id":"sample", "entry":"demo.Sample", "provides":["input"]},
                {"id":"receiver", "entry":"demo.Receiver", "inject":["input"], "optional":["pet"],
                 "description":{"zh-CN":"接收输入"}, "essential":true}
              ]
            }
            """;

    @Test
    void readsMultiplePluginDefinitionsWithoutLoadingClasses() throws IOException {
        PluginManifest manifest = read(MANIFEST);

        assertEquals("tools", manifest.packageId());
        assertEquals("工具", manifest.name().get("zh-CN"));
        assertEquals(2, manifest.plugins().size());
        PluginManifest.PluginDefinition sample = manifest.plugins().getFirst();
        assertEquals("demo.Sample", sample.entry());
        assertEquals(List.of("input"), sample.provides());
        assertTrue(sample.inject().isEmpty());
        assertTrue(sample.optional().isEmpty());
        assertTrue(sample.description().isEmpty());
        assertFalse(sample.essential());
        PluginManifest.PluginDefinition receiver = manifest.plugins().getLast();
        assertEquals(List.of("input"), receiver.inject());
        assertEquals(List.of("pet"), receiver.optional());
        assertEquals("接收输入", receiver.description().get("zh-CN"));
        assertTrue(receiver.essential());
        assertThrows(UnsupportedOperationException.class, () -> manifest.plugins().clear());
        assertThrows(UnsupportedOperationException.class, () -> receiver.inject().add("tray"));
    }

    @Test
    void readsCategoryAndDefaultsToFeature() throws IOException {
        assertEquals(PackageCategory.FEATURE, read(MANIFEST).packageCategory());
        String system = MANIFEST.replace("\"version\": \"0.1.0\",", "\"version\": \"0.1.0\", \"category\": \"system\",");
        assertEquals(PackageCategory.SYSTEM, read(system).packageCategory());
        String feature = MANIFEST.replace("\"version\": \"0.1.0\",", "\"version\": \"0.1.0\", \"category\": \"feature\",");
        assertEquals(PackageCategory.FEATURE, read(feature).packageCategory());
    }

    @Test
    void readsOptionalPackageDescription() throws IOException {
        assertTrue(read(MANIFEST).description().isEmpty());
        String described = MANIFEST.replace("\"version\": \"0.1.0\",",
                "\"version\": \"0.1.0\", \"description\": {\"zh-CN\": \"常用工具\"},");
        assertEquals("常用工具", read(described).description().get("zh-CN"));
    }

    @Test
    void rejectsUnknownCategory() {
        for (String category : new String[] {"SYSTEM", "", "tool"}) {
            String manifest = MANIFEST.replace("\"version\": \"0.1.0\",",
                    "\"version\": \"0.1.0\", \"category\": \"" + category + "\",");
            assertThrows(IOException.class, () -> read(manifest), category);
        }
    }

    @Test
    void rejectsMissingOrIncompatibleManifest() {
        assertThrows(IOException.class, () -> ManifestReader.read(null));
        IOException incompatible = assertThrows(IOException.class,
                () -> read(MANIFEST.replace("\"apiVersion\": 1", "\"apiVersion\": 2")));
        assertTrue(incompatible.getMessage().contains("不兼容"));
    }

    @Test
    void rejectsDuplicatePluginIdsAndInvalidServiceDeclarations() {
        assertThrows(IOException.class, () -> read(MANIFEST.replace("\"receiver\"", "\"sample\"")));
        assertThrows(IOException.class, () -> read(MANIFEST.replace("\"pet\"", "\"input\"")));
        assertThrows(IOException.class, () -> read(MANIFEST.replace("\"pet\"", "\"UPPER\"")));
    }

    @Test
    void letsTheCallerCloseItsStream() throws IOException {
        class TrackedStream extends ByteArrayInputStream {
            private boolean closed;

            TrackedStream() {
                super(MANIFEST.getBytes(StandardCharsets.UTF_8));
            }

            @Override
            public void close() {
                closed = true;
            }
        }

        try (var input = new TrackedStream()) {
            assertEquals("tools", ManifestReader.read(input).packageId());
            assertFalse(input.closed);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "null", "{}", "[]", "{"})
    void rejectsMalformedOrIncompleteContent(String input) {
        assertThrows(IOException.class, () -> read(input));
    }

    private static PluginManifest read(String json) throws IOException {
        try (var input = new ByteArrayInputStream(json.getBytes(StandardCharsets.UTF_8))) {
            return ManifestReader.read(input);
        }
    }
}
