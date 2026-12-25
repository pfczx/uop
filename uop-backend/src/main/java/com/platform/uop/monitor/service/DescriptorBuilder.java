package com.platform.uop.monitor.service;

import com.platform.uop.collector.CollectorRegistryService;
import com.platform.uop.collector.model.CollectorDefinition;
import com.platform.uop.collector.model.MetricDefinition;
import com.platform.uop.collector.model.ConfigDefinition;
import com.platform.uop.proto.v1.ConfigurationEntry;
import com.platform.uop.proto.v1.ConfigurationValue;
import com.platform.uop.proto.v1.MetricDescriptor;
import com.platform.uop.proto.v1.MonitorDescriptor;
import org.springframework.stereotype.Service;

import java.util.List;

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
            // collector prefix, e.g. "collector.disk.min_free_percent")
            for (ConfigDefinition c : def.getConfig()) {
                builder.addEntries(ConfigurationEntry.newBuilder()
                    .setKey(c.getKey())
                    .setValue(toProtoConfigValue(c.getType(), c.getDefault()))
                    .build());
            }
        }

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