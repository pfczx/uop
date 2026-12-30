package com.platform.uop.monitor.service;

import com.platform.uop.collector.CollectorRegistryService;
import com.platform.uop.collector.model.CollectorDefinition;
import com.platform.uop.collector.model.MetricDefinition;
import com.platform.uop.collector.model.ConfigDefinition;
import com.platform.uop.monitor.dto.DescriptorPatchRequest;
import com.platform.uop.proto.v1.ConfigurationEntry;
import com.platform.uop.proto.v1.ConfigurationValue;
import com.platform.uop.proto.v1.MetricDescriptor;
import com.platform.uop.proto.v1.MonitorDescriptor;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.LinkedHashSet;

@Service
public class DescriptorBuilder {

    private final CollectorRegistryService registry;

    public DescriptorBuilder(CollectorRegistryService registry) {
        this.registry = registry;
    }

    public com.platform.uop.proto.v1.MonitorDescriptor buildDescriptor(
            String monitorName, 
            String monitorId, 
            List<String> enabledCollectorIds) {
        return buildDescriptor(monitorName, monitorId, enabledCollectorIds, null);
    }

    public com.platform.uop.proto.v1.MonitorDescriptor buildDescriptor(
            String monitorName, 
            String monitorId, 
            List<String> enabledCollectorIds,
            Map<String, Map<String, String>> collectorConfig) {

        com.platform.uop.proto.v1.MonitorDescriptor.Builder builder = com.platform.uop.proto.v1.MonitorDescriptor.newBuilder()
            .setId(monitorId)
            .setName(monitorName)
            .setVersion("1.0")
            .setActive(true);

        for (String id : enabledCollectorIds) {
            CollectorDefinition def = registry.get(id);
            if (def == null) {
                throw new IllegalArgumentException("Unknown collector: " + id);
            }

            Map<String, String> overrides = (collectorConfig == null || collectorConfig.get(id) == null)
                ? Map.of()
                : collectorConfig.get(id);

            // Add metrics
            def.getMetrics().forEach(m -> builder.addMetrics(toProtoMetric(m)));

            // Add demanded_context entries
            for (MetricDefinition m : def.getMetrics()) {
                builder.addEntries(ConfigurationEntry.newBuilder()
                    .setKey("metric." + m.getName() + ".demanded_context")
                    .setValue(ConfigurationValue.newBuilder().setStringValue(m.getDemandedContext()).build())
                    .build());
            }

            // Add group_by defaults
            for (MetricDefinition m : def.getMetrics()) {
                builder.addEntries(ConfigurationEntry.newBuilder()
                    .setKey("metric." + m.getName() + ".group_by")
                    .setValue(com.platform.uop.proto.v1.ConfigurationValue.newBuilder().setStringValue(m.getDefaultGroupBy()).build())
                    .build());
            }

            // Add config defaults (registry config keys already carry the
            // collector prefix, e.g. "collector.disk.min_free_percent"),
            // overridden by any per-collector config values supplied at create time.
            // collectorConfig map is keyed by collectorId -> configKey -> value,
            // where configKey is the short name (e.g. "interval_seconds"), so we
            // strip the "collector.{id}." prefix from the registry key to look it up.
            String prefix = "collector." + id + ".";
            for (ConfigDefinition c : def.getConfig()) {
                String shortKey = c.getKey().startsWith(prefix)
                    ? c.getKey().substring(prefix.length())
                    : c.getKey();
                String value = overrides.containsKey(shortKey)
                    ? overrides.get(shortKey)
                    : c.getDefault();
                builder.addEntries(ConfigurationEntry.newBuilder()
                    .setKey(c.getKey())
                    .setValue(toProtoConfigValue(c.getType(), value))
                    .build());
            }
        }

        return builder.build();
    }

    /**
     * Merges entry additions/updates and removals into an existing descriptor,
     * preserving everything else (id, name, version, metrics, active flag).
     */
    public MonitorDescriptor mergeEntries(
            MonitorDescriptor existing,
            List<DescriptorPatchRequest.EntryPatch> addOrUpdate,
            List<String> removeKeys) {

        Set<String> toRemove = new LinkedHashSet<>(
            removeKeys == null ? List.<String>of() : removeKeys);

        Map<String, ConfigurationEntry> merged = new LinkedHashMap<>();
        for (ConfigurationEntry e : existing.getEntriesList()) {
            if (!toRemove.contains(e.getKey())) {
                merged.put(e.getKey(), e);
            }
        }
        List<DescriptorPatchRequest.EntryPatch> patches =
            addOrUpdate == null ? List.<DescriptorPatchRequest.EntryPatch>of() : addOrUpdate;
        for (DescriptorPatchRequest.EntryPatch p : patches) {
            ConfigurationValue.Builder vb = ConfigurationValue.newBuilder();
            switch (p.type() == null ? "STRING" : p.type().toUpperCase()) {
                case "INT", "LONG" -> vb.setIntValue(Long.parseLong(p.value()));
                case "DOUBLE" -> vb.setDoubleValue(Double.parseDouble(p.value()));
                case "BOOL" -> vb.setBoolValue(Boolean.parseBoolean(p.value()));
                case "STRING_LIST" -> vb.setStringValue(p.value());
                default -> vb.setStringValue(p.value());
            }
            merged.put(p.key(), ConfigurationEntry.newBuilder()
                .setKey(p.key())
                .setValue(vb.build())
                .build());
        }

        MonitorDescriptor.Builder builder = existing.toBuilder();
        builder.clearEntries();
        merged.values().forEach(builder::addEntries);

        return builder.build();
    }

    private MetricDescriptor toProtoMetric(MetricDefinition m) {
        com.platform.uop.proto.v1.MetricType type = parseMetricType(m.getType());
        com.platform.uop.proto.v1.ValueType valueType = parseValueType(m.getValueType());

        return MetricDescriptor.newBuilder()
            .setName(m.getName())
            .setDescription(m.getName())
            .setValueType(valueType)
            .setMetricType(type)
            .setUnit(m.getUnit())
            .build();
    }

    private com.platform.uop.proto.v1.MetricType parseMetricType(String type) {
        if (type == null) {
            return com.platform.uop.proto.v1.MetricType.METRIC_TYPE_GAUGE;
        }
        return switch (type.toUpperCase()) {
            case "METRIC_TYPE_GAUGE", "GAUGE" -> com.platform.uop.proto.v1.MetricType.METRIC_TYPE_GAUGE;
            case "METRIC_TYPE_COUNTER", "COUNTER" -> com.platform.uop.proto.v1.MetricType.METRIC_TYPE_COUNTER;
            case "METRIC_TYPE_STATE", "STATE" -> com.platform.uop.proto.v1.MetricType.METRIC_TYPE_STATE;
            case "METRIC_TYPE_INFO", "INFO" -> com.platform.uop.proto.v1.MetricType.METRIC_TYPE_INFO;
            default -> com.platform.uop.proto.v1.MetricType.METRIC_TYPE_GAUGE;
        };
    }

    private com.platform.uop.proto.v1.ValueType parseValueType(String type) {
        if (type == null) {
            return com.platform.uop.proto.v1.ValueType.VALUE_TYPE_DOUBLE;
        }
        return switch (type.toUpperCase()) {
            case "VALUE_TYPE_DOUBLE", "DOUBLE" -> com.platform.uop.proto.v1.ValueType.VALUE_TYPE_DOUBLE;
            case "VALUE_TYPE_INT64", "INT64" -> com.platform.uop.proto.v1.ValueType.VALUE_TYPE_INT64;
            case "VALUE_TYPE_UINT64", "UINT64" -> com.platform.uop.proto.v1.ValueType.VALUE_TYPE_UINT64;
            case "VALUE_TYPE_BOOL", "BOOL" -> com.platform.uop.proto.v1.ValueType.VALUE_TYPE_BOOL;
            case "VALUE_TYPE_STRING", "STRING" -> com.platform.uop.proto.v1.ValueType.VALUE_TYPE_STRING;
            default -> com.platform.uop.proto.v1.ValueType.VALUE_TYPE_DOUBLE;
        };
    }

    private com.platform.uop.proto.v1.ConfigurationValue toProtoConfigValue(String type, String value) {
        com.platform.uop.proto.v1.ConfigurationValue.Builder builder = com.platform.uop.proto.v1.ConfigurationValue.newBuilder();
        switch (type == null ? "" : type.toUpperCase()) {
            case "STRING":
            case "STRING_LIST":
                return builder.setStringValue(value).build();
            case "INT":
                return builder.setIntValue(Long.parseLong(value)).build();
            case "LONG":
                return builder.setIntValue(Long.parseLong(value)).build();
            case "DOUBLE":
                return builder.setDoubleValue(Double.parseDouble(value)).build();
            case "BOOL":
                return builder.setBoolValue(Boolean.parseBoolean(value)).build();
            default:
                return builder.setStringValue(value).build();
        }
    }
}