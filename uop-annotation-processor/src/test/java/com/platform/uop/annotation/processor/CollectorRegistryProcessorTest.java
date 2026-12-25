package com.platform.uop.annotation.processor;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import javax.annotation.processing.Messager;
import javax.annotation.processing.ProcessingEnvironment;
import javax.annotation.processing.RoundEnvironment;
import javax.lang.model.element.Element;
import javax.lang.model.element.ElementKind;
import javax.tools.Diagnostic;
import javax.tools.DiagnosticCollector;
import javax.tools.JavaCompiler;
import javax.tools.JavaFileObject;
import javax.tools.StandardJavaFileManager;
import javax.tools.ToolProvider;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

class CollectorRegistryProcessorTest {

    private static final String PROCESSOR_NAME = "com.platform.uop.annotation.processor.CollectorRegistryProcessor";

    // ------------------------------------------------------------------
    // Fixture sources
    // ------------------------------------------------------------------

    private static final String BASIC_SOURCE = """
            import com.platform.uop.agent.sdk.annotations.CollectorDefinition;
            import com.platform.uop.agent.sdk.annotations.ConfigEntry;
            import com.platform.uop.agent.sdk.annotations.ConfigType;
            import com.platform.uop.agent.sdk.annotations.MetricDefinition;
            import com.platform.uop.proto.v1.ValueType;

            class MetricDescriptor {
            }

            @CollectorDefinition(id = "basic", displayName = "Basic Collector", validationNote = "Basic collector")
            @ConfigEntry(key = "k1", type = ConfigType.STRING, description = "desc1", defaultValue = "x", required = true)
            @ConfigEntry(key = "k2", type = ConfigType.INT)
            class BasicCollector {
                @MetricDefinition(name = "latency", valueType = ValueType.VALUE_TYPE_DOUBLE, unit = "ms", demandedContext = "http", groupByOptions = {"zone", "host"}, defaultGroupBy = "zone")
                MetricDescriptor latency;

                @MetricDefinition(name = "", valueType = ValueType.VALUE_TYPE_INT64, unit = "count", demandedContext = "env")
                MetricDescriptor count;

                @MetricDefinition(name = "ignored", valueType = ValueType.VALUE_TYPE_STRING, unit = "", demandedContext = "")
                String notADescriptor;

                int plainField;
            }
            """;

    private static final String CONFIG_SOURCE = """
            import com.platform.uop.agent.sdk.annotations.CollectorDefinition;
            import com.platform.uop.agent.sdk.annotations.ConfigEntries;
            import com.platform.uop.agent.sdk.annotations.ConfigEntry;
            import com.platform.uop.agent.sdk.annotations.ConfigType;

            @CollectorDefinition(id = "config", displayName = "Config Collector", validationNote = "")
            @ConfigEntries({
                @ConfigEntry(key = "k1", type = ConfigType.STRING, description = "fromContainer")
            })
            class ConfigCollector {
            }
            """;

    private static final String DUPLICATE_ID_SOURCE = """
            import com.platform.uop.agent.sdk.annotations.CollectorDefinition;
            import com.platform.uop.agent.sdk.annotations.MetricDefinition;
            import com.platform.uop.proto.v1.ValueType;

            class MetricDescriptor {
            }

            @CollectorDefinition(id = "dup", displayName = "First", validationNote = "")
            class DupA {
                @MetricDefinition(name = "metricA", valueType = ValueType.VALUE_TYPE_INT64, unit = "u", demandedContext = "c")
                MetricDescriptor f;
            }

            @CollectorDefinition(id = "dup", displayName = "Second", validationNote = "")
            class DupB {
                @MetricDefinition(name = "metricB", valueType = ValueType.VALUE_TYPE_INT64, unit = "u", demandedContext = "c")
                MetricDescriptor f;
            }
            """;

    private static final String CONTROL_CHAR_SOURCE = """
            import com.platform.uop.agent.sdk.annotations.CollectorDefinition;
            import com.platform.uop.agent.sdk.annotations.ConfigEntry;
            import com.platform.uop.agent.sdk.annotations.ConfigType;

            @CollectorDefinition(id = "ctrl", displayName = "Ctrl", validationNote = "n")
            @ConfigEntry(key = "k", type = ConfigType.STRING, description = "d\u0001", defaultValue = "x", required = true)
            class CtrlCollector {
            }
            """;

    private static final String INVALID_ID_SOURCE = """
            import com.platform.uop.agent.sdk.annotations.CollectorDefinition;

            @CollectorDefinition(id = "bad/id", displayName = "Bad", validationNote = "")
            class BadCollector {
            }
            """;

    private static final String SAFE_ID_SOURCE = """
            import com.platform.uop.agent.sdk.annotations.CollectorDefinition;

            @CollectorDefinition(id = "safe.id-1_x", displayName = "Safe", validationNote = "")
            class SafeCollector {
            }
            """;

    // ------------------------------------------------------------------
    // Helpers to run the processor through the system Java compiler
    // ------------------------------------------------------------------

    private static List<Path> compile(List<String> sources) throws Exception {
        CompileResult result = compileResult(sources);
        if (!result.succeeded) {
            throw new AssertionError("Fixture compilation failed: " + result.diagnostics);
        }
        return result.jsonFiles;
    }

    private static CompileResult compileResult(List<String> sources) throws Exception {
        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        if (compiler == null) {
            throw new IllegalStateException("System Java compiler is not available");
        }
        Path dir = Files.createTempDirectory("uop-ap-test");
        Path srcDir = dir.resolve("src");
        Files.createDirectories(srcDir);
        Path outDir = dir.resolve("out");
        Files.createDirectories(outDir);

        List<Path> files = new ArrayList<>();
        for (int i = 0; i < sources.size(); i++) {
            Path p = srcDir.resolve("Source" + i + ".java");
            Files.writeString(p, sources.get(i));
            files.add(p);
        }

        String classpath = System.getProperty("java.class.path");
        DiagnosticCollector<JavaFileObject> diagnostics = new DiagnosticCollector<>();
        StandardJavaFileManager fileManager = compiler.getStandardFileManager(diagnostics, null, null);

        List<String> options = new ArrayList<>();
        options.add("-classpath");
        options.add(classpath);
        options.add("-processor");
        options.add(PROCESSOR_NAME);
        options.add("-d");
        options.add(outDir.toString());

        List<java.io.File> fileList = new ArrayList<>();
        for (Path f : files) {
            fileList.add(f.toFile());
        }
        Iterable<? extends JavaFileObject> units = fileManager.getJavaFileObjectsFromFiles(fileList);
        JavaCompiler.CompilationTask task = compiler.getTask(null, fileManager, diagnostics, options, null, units);
        boolean succeeded = task.call();

        List<Path> jsonFiles = new ArrayList<>();
        try (Stream<Path> stream = Files.walk(outDir)) {
            stream.filter(p -> p.getFileName().toString().endsWith(".json")).forEach(jsonFiles::add);
        }
        return new CompileResult(succeeded, new ArrayList<>(diagnostics.getDiagnostics()), jsonFiles);
    }

    private static final class CompileResult {
        final boolean succeeded;
        final List<Diagnostic> diagnostics;
        final List<Path> jsonFiles;

        CompileResult(boolean succeeded, List<Diagnostic> diagnostics, List<Path> jsonFiles) {
            this.succeeded = succeeded;
            this.diagnostics = diagnostics;
            this.jsonFiles = jsonFiles;
        }
    }

    // ------------------------------------------------------------------
    // Tests
    // ------------------------------------------------------------------

    @Test
    void generatesRegistryJsonForCollectorWithMetricsAndConfigs() throws Exception {
        List<Path> jsonFiles = compile(List.of(BASIC_SOURCE));
        assertEquals(1, jsonFiles.size());
        assertEquals("basic.json", jsonFiles.get(0).getFileName().toString());
        String content = Files.readString(jsonFiles.get(0));

        assertTrue(content.contains("\"id\": \"basic\","), content);
        assertTrue(content.contains("\"displayName\": \"Basic Collector\","), content);
        assertTrue(content.contains("\"validationNote\": \"Basic collector\","), content);

        // latency metric (default metric type is METRIC_TYPE_GAUGE)
        assertTrue(content.contains("\"name\": \"latency\","), content);
        assertTrue(content.contains("\"type\": \"METRIC_TYPE_GAUGE\","), content);
        assertTrue(content.contains("\"valueType\": \"VALUE_TYPE_DOUBLE\","), content);
        assertTrue(content.contains("\"unit\": \"ms\","), content);
        assertTrue(content.contains("\"demandedContext\": \"http\","), content);
        assertTrue(content.contains("\"groupByOptions\": [\"zone\", \"host\"]"), content);
        assertTrue(content.contains("\"defaultGroupBy\": \"zone\""), content);

        // count metric: empty @MetricDefinition name falls back to the field name
        assertTrue(content.contains("\"name\": \"count\","), content);
        assertTrue(content.contains("\"groupByOptions\": []"), content);
        assertTrue(content.contains("\"valueType\": \"VALUE_TYPE_INT64\","), content);
        assertTrue(content.contains("\"unit\": \"count\","), content);
        assertTrue(content.contains("\"demandedContext\": \"env\","), content);

        // field with @MetricDefinition but not a MetricDescriptor is skipped
        assertFalse(content.contains("ignored"));
        assertFalse(content.contains("notADescriptor"));

        // configs
        assertTrue(content.contains("\"key\": \"k1\","), content);
        assertTrue(content.contains("\"type\": \"STRING\","), content);
        assertTrue(content.contains("\"description\": \"desc1\","), content);
        assertTrue(content.contains("\"default\": \"x\","), content);
        assertTrue(content.contains("\"required\": true"), content);

        assertTrue(content.contains("\"key\": \"k2\","), content);
        assertTrue(content.contains("\"type\": \"INT\","), content);
        assertTrue(content.contains("\"required\": false"), content);
    }

    @Test
    void collectsConfigsFromEntriesAnnotation() throws Exception {
        List<Path> jsonFiles = compile(List.of(CONFIG_SOURCE));
        assertEquals(1, jsonFiles.size());
        assertEquals("config.json", jsonFiles.get(0).getFileName().toString());
        String content = Files.readString(jsonFiles.get(0));

        // k1 comes from the @ConfigEntries container
        assertTrue(content.contains("\"key\": \"k1\","), content);
        assertTrue(content.contains("\"description\": \"fromContainer\","), content);
    }

    @Test
    void escapesControlCharactersInGeneratedJson() throws Exception {
        List<Path> jsonFiles = compile(List.of(CONTROL_CHAR_SOURCE));
        assertEquals(1, jsonFiles.size());
        assertEquals("ctrl.json", jsonFiles.get(0).getFileName().toString());
        String content = Files.readString(jsonFiles.get(0));
        // the raw control character must not appear in the JSON, only its escape sequence
        assertFalse(content.contains("d\u0001"), content);
        assertTrue(content.contains("\"description\": \"d\\u0001\""), content);
    }

    @Test
    void reportsErrorForDuplicateCollectorId() throws Exception {
        CompileResult result = compileResult(List.of(DUPLICATE_ID_SOURCE));
        assertFalse(result.succeeded);

        // the second collector with id "dup" must be reported as an error
        assertTrue(result.diagnostics.stream()
                .anyMatch(d -> d.getKind() == Diagnostic.Kind.ERROR
                    && "Duplicate collector id: dup".equals(d.getMessage(null))),
            "Expected duplicate id error, got: " + result.diagnostics);

        // only the first collector with id "dup" produces a registry file
        assertEquals(1, result.jsonFiles.size());
        assertEquals("dup.json", result.jsonFiles.get(0).getFileName().toString());
    }

    @Test
    void reportsErrorForInvalidCollectorId() throws Exception {
        CompileResult result = compileResult(List.of(INVALID_ID_SOURCE));
        assertFalse(result.succeeded);

        assertTrue(result.diagnostics.stream()
                .anyMatch(d -> d.getKind() == Diagnostic.Kind.ERROR
                    && "Invalid collector id: bad/id".equals(d.getMessage(null))),
            "Expected invalid collector id error, got: " + result.diagnostics);
    }

    @Test
    void acceptsSafeCollectorIds() throws Exception {
        List<Path> jsonFiles = compile(List.of(SAFE_ID_SOURCE));
        assertEquals(1, jsonFiles.size());
        assertEquals("safe.id-1_x.json", jsonFiles.get(0).getFileName().toString());
    }

    @Test
    void reportsErrorWhenCollectorDefinitionIsNotOnAClass() throws Exception {
        List<Object> messages = new ArrayList<>();
        InvocationHandler messagerHandler = (proxy, method, args) -> {
            if (method.getName().equals("printMessage")) {
                messages.add(args);
            }
            return null;
        };
        Object messager = Proxy.newProxyInstance(
                getClass().getClassLoader(),
                new Class<?>[] {Messager.class},
                messagerHandler);

        InvocationHandler envHandler = (proxy, method, args) -> {
            if (method.getName().equals("getMessager")) {
                return messager;
            }
            return null;
        };
        Object processingEnv = Proxy.newProxyInstance(
                getClass().getClassLoader(),
                new Class<?>[] {ProcessingEnvironment.class},
                envHandler);

        InvocationHandler elementHandler = (proxy, method, args) -> {
            if (method.getName().equals("getKind")) {
                return ElementKind.METHOD;
            }
            return null;
        };
        Object element = Proxy.newProxyInstance(
                getClass().getClassLoader(),
                new Class<?>[] {Element.class},
                elementHandler);

        InvocationHandler roundEnvHandler = (proxy, method, args) -> {
            if (method.getName().equals("processingOver")) {
                return Boolean.FALSE;
            }
            if (method.getName().equals("getElementsAnnotatedWith")) {
                return java.util.Collections.singleton(element);
            }
            return null;
        };
        Object roundEnv = Proxy.newProxyInstance(
                getClass().getClassLoader(),
                new Class<?>[] {RoundEnvironment.class},
                roundEnvHandler);

        CollectorRegistryProcessor processor = new CollectorRegistryProcessor();
        processor.init((ProcessingEnvironment) processingEnv);
        boolean result = processor.process(null, (RoundEnvironment) roundEnv);

        assertTrue(result);
        assertEquals(1, messages.size());
        Object[] msgArgs = (Object[]) messages.get(0);
        assertEquals(javax.tools.Diagnostic.Kind.ERROR, msgArgs[0]);
        assertEquals("@CollectorDefinition must be on a class", msgArgs[1]);
        assertNotNull(msgArgs[2]);
    }

    // ------------------------------------------------------------------
    // Tests for the private inner classes (MetricInfo, ConfigInfo)
    // ------------------------------------------------------------------

    @Test
    void metricInfoIsBuiltWithExpectedValues() throws Exception {
        Class<?> clazz = Class.forName("com.platform.uop.annotation.processor.CollectorRegistryProcessor$MetricInfo");
        Constructor<?> ctor = clazz.getDeclaredConstructor(
                String.class, String.class, String.class, String.class, String.class, String[].class, String.class);
        ctor.setAccessible(true);
        Object info = ctor.newInstance(new Object[] {
                "latency", "METRIC_TYPE_COUNTER", "VALUE_TYPE_INT64", "ms", "http", new String[] {"zone", "host"}, "zone"
        });

        assertEquals("latency", readField(clazz, "name", info));
        assertEquals("METRIC_TYPE_COUNTER", readField(clazz, "type", info));
        assertEquals("VALUE_TYPE_INT64", readField(clazz, "valueType", info));
        assertEquals("ms", readField(clazz, "unit", info));
        assertEquals("http", readField(clazz, "demandedContext", info));
        assertArrayEquals(new String[] {"zone", "host"}, (String[]) readField(clazz, "groupByOptions", info));
        assertEquals("zone", readField(clazz, "defaultGroupBy", info));
    }

    @Test
    void configInfoIsBuiltWithExpectedValues() throws Exception {
        Class<?> clazz = Class.forName("com.platform.uop.annotation.processor.CollectorRegistryProcessor$ConfigInfo");
        Constructor<?> ctor = clazz.getDeclaredConstructor(
                String.class, String.class, String.class, String.class, boolean.class);
        ctor.setAccessible(true);
        Object info = ctor.newInstance(new Object[] {"k1", "STRING", "desc", "x", true});

        assertEquals("k1", readField(clazz, "key", info));
        assertEquals("STRING", readField(clazz, "type", info));
        assertEquals("desc", readField(clazz, "description", info));
        assertEquals("x", readField(clazz, "defaultValue", info));
        assertEquals(true, readField(clazz, "required", info));
    }

    @Test
    void escapeJsonHandlesNullAndSpecialCharacters() throws Exception {
        CollectorRegistryProcessor processor = new CollectorRegistryProcessor();
        Method escapeJson = CollectorRegistryProcessor.class.getDeclaredMethod("escapeJson", String.class);
        escapeJson.setAccessible(true);

        assertEquals("", escapeJson.invoke(processor, new Object[] {null}));

        Object result = escapeJson.invoke(processor, new Object[] {"a\"b\\c\nd\te"});
        assertEquals("a\\\"b\\\\c\\nd\\te", result.toString());

        // other C0 control characters must be escaped as a unicode escape sequence
        String input = "a\u0001b\u001Fc";
        Object escaped = escapeJson.invoke(processor, new Object[] {input});
        assertEquals("a\\u0001b\\u001fc", escaped.toString());

        // every control character other than the named escapes is a unicode escape sequence
        for (int c = 0; c < 0x20; c++) {
            if (c == '\n' || c == '\r' || c == '\t') {
                continue;
            }
            String value = "x" + (char) c;
            Object escapedChar = escapeJson.invoke(processor, new Object[] {value});
            assertEquals("x\\u" + String.format("%04x", c), escapedChar.toString(),
                "unexpected escaping for control char U+" + Integer.toHexString(c));
        }
    }

    private static Object readField(Class<?> clazz, String name, Object target) throws Exception {
        Field field = clazz.getDeclaredField(name);
        field.setAccessible(true);
        return field.get(target);
    }
}
