package com.platform.uop.annotation.processor;

import com.platform.uop.agent.sdk.annotations.CollectorDefinition;
import com.platform.uop.agent.sdk.annotations.ConfigEntries;
import com.platform.uop.agent.sdk.annotations.ConfigEntry;
import com.platform.uop.agent.sdk.annotations.MetricDefinition;
import com.platform.uop.proto.v1.MetricType;
import com.platform.uop.proto.v1.ValueType;

import javax.annotation.processing.*;
import javax.lang.model.SourceVersion;
import javax.lang.model.element.*;
import javax.lang.model.type.TypeMirror;
import javax.tools.Diagnostic;
import javax.tools.FileObject;
import javax.tools.StandardLocation;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.stream.Collectors;

@SupportedAnnotationTypes("com.platform.uop.agent.sdk.annotations.CollectorDefinition")
@SupportedSourceVersion(SourceVersion.RELEASE_21)
public class CollectorRegistryProcessor extends AbstractProcessor {

    private Filer filer;
    private Messager messager;
    private final Set<String> processedCollectors = new HashSet<>();

    @Override
    public synchronized void init(ProcessingEnvironment processingEnv) {
        super.init(processingEnv);
        this.filer = processingEnv.getFiler();
        this.messager = processingEnv.getMessager();
    }

    @Override
    public boolean process(Set<? extends TypeElement> annotations, RoundEnvironment roundEnv) {
        if (roundEnv.processingOver()) {
            return false;
        }

        for (Element element : roundEnv.getElementsAnnotatedWith(CollectorDefinition.class)) {
            if (element.getKind() != ElementKind.CLASS) {
                messager.printMessage(Diagnostic.Kind.ERROR,
                    "@CollectorDefinition must be on a class", element);
                continue;
            }

            TypeElement collectorClass = (TypeElement) element;
            CollectorDefinition collectorDef = collectorClass.getAnnotation(CollectorDefinition.class);

            String collectorId = collectorDef.id();
            if (processedCollectors.contains(collectorId)) {
                continue;
            }

            List<MetricInfo> metrics = new ArrayList<>();
            for (Element enclosed : collectorClass.getEnclosedElements()) {
                if (enclosed.getKind() == ElementKind.FIELD) {
                    MetricDefinition metricDef = enclosed.getAnnotation(MetricDefinition.class);
                    if (metricDef != null) {
                        MetricInfo info = extractMetricInfo(enclosed, metricDef);
                        if (info != null) {
                            metrics.add(info);
                        }
                    }
                }
            }

            List<ConfigInfo> configs = extractConfigs(collectorClass);

            generateRegistryJson(collectorId, collectorDef.displayName(),
                collectorDef.validationNote(), metrics, configs);

            processedCollectors.add(collectorId);
        }

        return true;
    }

    private List<ConfigInfo> extractConfigs(TypeElement collectorClass) {
        List<ConfigInfo> configs = new ArrayList<>();

        ConfigEntries configEntries = collectorClass.getAnnotation(ConfigEntries.class);
        if (configEntries != null) {
            for (ConfigEntry entry : configEntries.value()) {
                configs.add(new ConfigInfo(
                    entry.key(),
                    entry.type().name(),
                    entry.description(),
                    entry.defaultValue(),
                    entry.required()
                ));
            }
        }

        for (ConfigEntry entry : collectorClass.getAnnotationsByType(ConfigEntry.class)) {
            boolean alreadyAdded = configs.stream().anyMatch(c -> c.key.equals(entry.key()));
            if (!alreadyAdded) {
                configs.add(new ConfigInfo(
                    entry.key(),
                    entry.type().name(),
                    entry.description(),
                    entry.defaultValue(),
                    entry.required()
                ));
            }
        }

        return configs;
    }

    private MetricInfo extractMetricInfo(Element field, MetricDefinition def) {
        TypeMirror fieldType = field.asType();
        if (!fieldType.toString().contains("MetricDescriptor")) {
            messager.printMessage(Diagnostic.Kind.WARNING,
                "Field " + field.getSimpleName() + " is not a MetricDescriptor, skipping", field);
            return null;
        }

        String name = def.name();
        if (name.isEmpty()) {
            name = field.getSimpleName().toString();
        }

        return new MetricInfo(
            name,
            def.type().name(),
            def.valueType().name(),
            def.unit(),
            def.demandedContext(),
            def.groupByOptions(),
            def.defaultGroupBy()
        );
    }

    private void generateRegistryJson(String collectorId, String displayName, String validationNote,
                                       List<MetricInfo> metrics, List<ConfigInfo> configs) {
        try {
            StringBuilder json = new StringBuilder();
            json.append("{\n");
            json.append("  \"id\": \"").append(escapeJson(collectorId)).append("\",\n");
            json.append("  \"displayName\": \"").append(escapeJson(displayName)).append("\",\n");
            json.append("  \"validationNote\": \"").append(escapeJson(validationNote)).append("\",\n");
            json.append("  \"metrics\": [\n");

            for (int i = 0; i < metrics.size(); i++) {
                MetricInfo m = metrics.get(i);
                json.append("    {\n");
                json.append("      \"name\": \"").append(escapeJson(m.name)).append("\",\n");
                json.append("      \"type\": \"").append(m.type).append("\",\n");
                json.append("      \"valueType\": \"").append(m.valueType).append("\",\n");
                json.append("      \"unit\": \"").append(escapeJson(m.unit)).append("\",\n");
                json.append("      \"demandedContext\": \"").append(escapeJson(m.demandedContext)).append("\",\n");
                json.append("      \"groupByOptions\": [");
                for (int j = 0; j < m.groupByOptions.length; j++) {
                    if (j > 0) json.append(", ");
                    json.append("\"").append(escapeJson(m.groupByOptions[j])).append("\"");
                }
                json.append("],\n");
                json.append("      \"defaultGroupBy\": \"").append(escapeJson(m.defaultGroupBy)).append("\"\n");
                json.append("    }");
                if (i < metrics.size() - 1) json.append(",");
                json.append("\n");
            }

            json.append("  ],\n");
            json.append("  \"config\": [\n");

            for (int i = 0; i < configs.size(); i++) {
                ConfigInfo c = configs.get(i);
                json.append("    {\n");
                json.append("      \"key\": \"").append(escapeJson(c.key)).append("\",\n");
                json.append("      \"type\": \"").append(c.type).append("\",\n");
                json.append("      \"description\": \"").append(escapeJson(c.description)).append("\",\n");
                json.append("      \"default\": \"").append(escapeJson(c.defaultValue)).append("\",\n");
                json.append("      \"required\": ").append(c.required).append("\n");
                json.append("    }");
                if (i < configs.size() - 1) json.append(",");
                json.append("\n");
            }

            json.append("  ]\n");
            json.append("}\n");

            FileObject resource = filer.createResource(
                StandardLocation.CLASS_OUTPUT,
                "",
                "collectors-registry/" + collectorId + ".json"
            );
            try (Writer writer = resource.openWriter()) {
                writer.write(json.toString());
            }

            messager.printMessage(Diagnostic.Kind.NOTE,
                "Generated registry: collectors-registry/" + collectorId + ".json");

        } catch (IOException e) {
            messager.printMessage(Diagnostic.Kind.ERROR,
                "Failed to generate registry JSON: " + e.getMessage());
        }
    }

    private String escapeJson(String s) {
        if (s == null) return "";
        return s.replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\n", "\\n")
                .replace("\r", "\\r")
                .replace("\t", "\\t");
    }

    private static class MetricInfo {
        final String name;
        final String type;
        final String valueType;
        final String unit;
        final String demandedContext;
        final String[] groupByOptions;
        final String defaultGroupBy;

        MetricInfo(String name, String type, String valueType, String unit,
                   String demandedContext, String[] groupByOptions, String defaultGroupBy) {
            this.name = name;
            this.type = type;
            this.valueType = valueType;
            this.unit = unit;
            this.demandedContext = demandedContext;
            this.groupByOptions = groupByOptions;
            this.defaultGroupBy = defaultGroupBy;
        }
    }

    private static class ConfigInfo {
        final String key;
        final String type;
        final String description;
        final String defaultValue;
        final boolean required;

        ConfigInfo(String key, String type, String description, String defaultValue, boolean required) {
            this.key = key;
            this.type = type;
            this.description = description;
            this.defaultValue = defaultValue;
            this.required = required;
        }
    }
}