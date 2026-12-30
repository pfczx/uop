package com.platform.uop.collectors;

import com.platform.uop.agent.sdk.Collector;
import com.platform.uop.agent.sdk.CollectorConfig;
import com.platform.uop.agent.sdk.CollectorConfigValidator;
import com.platform.uop.agent.sdk.annotations.CollectorDefinition;
import com.platform.uop.agent.sdk.annotations.ConfigEntries;
import com.platform.uop.agent.sdk.annotations.ConfigEntry;
import com.platform.uop.agent.sdk.annotations.ConfigType;
import com.platform.uop.agent.sdk.annotations.MetricDefinition;
import com.platform.uop.proto.v1.ConfigurationEntry;
import com.platform.uop.proto.v1.ConfigurationValue;
import com.platform.uop.proto.v1.Context;
import com.platform.uop.proto.v1.KeyValue;
import com.platform.uop.proto.v1.MetricDescriptor;
import com.platform.uop.proto.v1.MetricType;
import com.platform.uop.proto.v1.Observation;
import com.platform.uop.proto.v1.Value;
import com.platform.uop.proto.v1.ValueType;

import com.google.protobuf.util.Timestamps;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import oshi.SystemInfo;
import oshi.hardware.GlobalMemory;
import oshi.hardware.VirtualMemory;

@CollectorDefinition(
    id = "memory",
    displayName = "Memory Usage",
    validationNote = ""
)
@ConfigEntries({
    @ConfigEntry(key = "collector.memory.interval_seconds", type = ConfigType.INT,
        description = "Collection interval in seconds", defaultValue = "10", required = false)
})
@Component
public class MemoryCollector implements Collector, CollectorConfigValidator {

    @MetricDefinition(
        name = "memory.usage_percent",
        type = MetricType.METRIC_TYPE_GAUGE,
        valueType = ValueType.VALUE_TYPE_DOUBLE,
        unit = "percent",
        demandedContext = "",
        groupByOptions = {},
        defaultGroupBy = ""
    )
    private static final MetricDescriptor MEMORY_USAGE_PERCENT = MetricDescriptor.newBuilder()
        .setName("memory.usage_percent")
        .setDescription("Memory usage percentage")
        .setValueType(ValueType.VALUE_TYPE_DOUBLE)
        .setMetricType(MetricType.METRIC_TYPE_GAUGE)
        .setUnit("percent")
        .build();

    @MetricDefinition(
        name = "memory.used_bytes",
        type = MetricType.METRIC_TYPE_GAUGE,
        valueType = ValueType.VALUE_TYPE_INT64,
        unit = "bytes",
        demandedContext = "",
        groupByOptions = {},
        defaultGroupBy = ""
    )
    private static final MetricDescriptor MEMORY_USED_BYTES = MetricDescriptor.newBuilder()
        .setName("memory.used_bytes")
        .setDescription("Used memory in bytes")
        .setValueType(ValueType.VALUE_TYPE_INT64)
        .setMetricType(MetricType.METRIC_TYPE_GAUGE)
        .setUnit("bytes")
        .build();

    @MetricDefinition(
        name = "memory.free_bytes",
        type = MetricType.METRIC_TYPE_GAUGE,
        valueType = ValueType.VALUE_TYPE_INT64,
        unit = "bytes",
        demandedContext = "",
        groupByOptions = {},
        defaultGroupBy = ""
    )
    private static final MetricDescriptor MEMORY_FREE_BYTES = MetricDescriptor.newBuilder()
        .setName("memory.free_bytes")
        .setDescription("Free (available) memory in bytes")
        .setValueType(ValueType.VALUE_TYPE_INT64)
        .setMetricType(MetricType.METRIC_TYPE_GAUGE)
        .setUnit("bytes")
        .build();

    @MetricDefinition(
        name = "memory.total_bytes",
        type = MetricType.METRIC_TYPE_GAUGE,
        valueType = ValueType.VALUE_TYPE_INT64,
        unit = "bytes",
        demandedContext = "",
        groupByOptions = {},
        defaultGroupBy = ""
    )
    private static final MetricDescriptor MEMORY_TOTAL_BYTES = MetricDescriptor.newBuilder()
        .setName("memory.total_bytes")
        .setDescription("Total memory in bytes")
        .setValueType(ValueType.VALUE_TYPE_INT64)
        .setMetricType(MetricType.METRIC_TYPE_GAUGE)
        .setUnit("bytes")
        .build();

    @MetricDefinition(
        name = "memory.swap_used_bytes",
        type = MetricType.METRIC_TYPE_GAUGE,
        valueType = ValueType.VALUE_TYPE_INT64,
        unit = "bytes",
        demandedContext = "",
        groupByOptions = {},
        defaultGroupBy = ""
    )
    private static final MetricDescriptor MEMORY_SWAP_USED_BYTES = MetricDescriptor.newBuilder()
        .setName("memory.swap_used_bytes")
        .setDescription("Used swap memory in bytes")
        .setValueType(ValueType.VALUE_TYPE_INT64)
        .setMetricType(MetricType.METRIC_TYPE_GAUGE)
        .setUnit("bytes")
        .build();

    @MetricDefinition(
        name = "memory.swap_free_bytes",
        type = MetricType.METRIC_TYPE_GAUGE,
        valueType = ValueType.VALUE_TYPE_INT64,
        unit = "bytes",
        demandedContext = "",
        groupByOptions = {},
        defaultGroupBy = ""
    )
    private static final MetricDescriptor MEMORY_SWAP_FREE_BYTES = MetricDescriptor.newBuilder()
        .setName("memory.swap_free_bytes")
        .setDescription("Free swap memory in bytes")
        .setValueType(ValueType.VALUE_TYPE_INT64)
        .setMetricType(MetricType.METRIC_TYPE_GAUGE)
        .setUnit("bytes")
        .build();

    @MetricDefinition(
        name = "memory.swap_total_bytes",
        type = MetricType.METRIC_TYPE_GAUGE,
        valueType = ValueType.VALUE_TYPE_INT64,
        unit = "bytes",
        demandedContext = "",
        groupByOptions = {},
        defaultGroupBy = ""
    )
    private static final MetricDescriptor MEMORY_SWAP_TOTAL_BYTES = MetricDescriptor.newBuilder()
        .setName("memory.swap_total_bytes")
        .setDescription("Total swap memory in bytes")
        .setValueType(ValueType.VALUE_TYPE_INT64)
        .setMetricType(MetricType.METRIC_TYPE_GAUGE)
        .setUnit("bytes")
        .build();

    private final SystemInfo systemInfo = new SystemInfo();
    private MemoryConfig config;

    @Override
    public String collectorId() {
        return "memory";
    }

    @Override
    public List<MetricDescriptor> getDescriptors() {
        return List.of(
            MEMORY_USAGE_PERCENT,
            MEMORY_USED_BYTES,
            MEMORY_FREE_BYTES,
            MEMORY_TOTAL_BYTES,
            MEMORY_SWAP_USED_BYTES,
            MEMORY_SWAP_FREE_BYTES,
            MEMORY_SWAP_TOTAL_BYTES);
    }

    @Override
    public List<String> validateConfig(com.platform.uop.proto.v1.MonitorDescriptor descriptor) {
        List<String> errors = new ArrayList<>();
        for (ConfigEntry configEntry : CONFIG_ENTRY_DEFS) {
            String key = configEntry.key();
            ConfigurationEntry entry = findConfigurationEntry(descriptor, key).orElse(null);
            if (entry == null) {
                if (configEntry.required()) {
                    errors.add("Missing required config entry '" + key + "'");
                }
                continue;
            }
            if (!matchesConfigType(configEntry, entry)) {
                errors.add("Config entry '" + key + "' must be of type " + configEntry.type());
                continue;
            }
            ConfigurationValue value = entry.getValue();
            switch (configEntry.type()) {
                case DOUBLE -> {
                    double doubleValue = value.getDoubleValue();
                    if (doubleValue < 0.0 || doubleValue > 100.0) {
                        errors.add("Config entry '" + key + "' must be between 0 and 100");
                    }
                }
                case INT -> {
                    if (value.getIntValue() <= 0) {
                        errors.add("Config entry '" + key + "' must be a positive integer");
                    }
                }
                case LONG -> {
                    if (value.getUintValue() <= 0) {
                        errors.add("Config entry '" + key + "' must be a positive integer");
                    }
                }
                default -> {
                    // STRING and STRING_LIST have no range constraints
                }
            }
        }
        return errors;
    }

    @Override
    public Duration getInterval() {
        return config != null ? config.interval() : Duration.ofSeconds(1);
    }

    @Override
    public CollectorConfigValidator getValidator() {
        return this;
    }

    @Override
    public boolean supports(Collector collector) {
        return collector instanceof MemoryCollector;
    }

    @Override
    public com.platform.uop.agent.sdk.CollectorConfig parseConfig(com.platform.uop.proto.v1.MonitorDescriptor descriptor) {
        int intervalSeconds = parseInt(descriptor, "collector.memory.interval_seconds", 10);

        return new MemoryConfig(intervalSeconds);
    }

    @Override
    public void initialize(com.platform.uop.agent.sdk.CollectorConfig config) {
        this.config = (MemoryConfig) config;
    }

    @Override
    public List<Observation> collect() {
        List<Observation> observations = new ArrayList<>();

        com.google.protobuf.Timestamp timestamp = Timestamps.fromMillis(System.currentTimeMillis());

        GlobalMemory memory = systemInfo.getHardware().getMemory();
        long total = memory.getTotal();
        long available = memory.getAvailable();
        long used = total - available;
        double usagePercent = total > 0 ? (double) used / total * 100.0 : 0.0;

        VirtualMemory swap = memory.getVirtualMemory();
        long swapTotal = swap.getSwapTotal();
        long swapUsed = swap.getSwapUsed();
        long swapFree = swapTotal - swapUsed;

        Context emptyContext = Context.newBuilder().build();

        // memory.usage_percent
        observations.add(Observation.newBuilder()
            .setMetric("memory.usage_percent")
            .setValue(Value.newBuilder().setDoubleValue(usagePercent).build())
            .setTimestamp(timestamp)
            .setContext(emptyContext)
            .build());

        // memory.used_bytes
        observations.add(Observation.newBuilder()
            .setMetric("memory.used_bytes")
            .setValue(Value.newBuilder().setIntValue(used).build())
            .setTimestamp(timestamp)
            .setContext(emptyContext)
            .build());

        // memory.free_bytes
        observations.add(Observation.newBuilder()
            .setMetric("memory.free_bytes")
            .setValue(Value.newBuilder().setIntValue(available).build())
            .setTimestamp(timestamp)
            .setContext(emptyContext)
            .build());

        // memory.total_bytes
        observations.add(Observation.newBuilder()
            .setMetric("memory.total_bytes")
            .setValue(Value.newBuilder().setIntValue(total).build())
            .setTimestamp(timestamp)
            .setContext(emptyContext)
            .build());

        // memory.swap_used_bytes
        observations.add(Observation.newBuilder()
            .setMetric("memory.swap_used_bytes")
            .setValue(Value.newBuilder().setIntValue(swapUsed).build())
            .setTimestamp(timestamp)
            .setContext(emptyContext)
            .build());

        // memory.swap_free_bytes
        observations.add(Observation.newBuilder()
            .setMetric("memory.swap_free_bytes")
            .setValue(Value.newBuilder().setIntValue(swapFree).build())
            .setTimestamp(timestamp)
            .setContext(emptyContext)
            .build());

        // memory.swap_total_bytes
        observations.add(Observation.newBuilder()
            .setMetric("memory.swap_total_bytes")
            .setValue(Value.newBuilder().setIntValue(swapTotal).build())
            .setTimestamp(timestamp)
            .setContext(emptyContext)
            .build());

        return observations;
    }

    public record MemoryConfig(
        int intervalSeconds
    ) implements com.platform.uop.agent.sdk.CollectorConfig {
        @Override
        public Duration interval() {
            return Duration.ofSeconds(intervalSeconds);
        }
    }

    private static int parseInt(com.platform.uop.proto.v1.MonitorDescriptor descriptor, String key, int defaultValue) {
        ConfigurationValue value = findConfigurationValue(descriptor, key);
        if (value == null) return defaultValue;
        if (value.getValueCase() != ConfigurationValue.ValueCase.INT_VALUE) {
            throw new IllegalArgumentException("Config entry '" + key + "' must be an int");
        }
        long longValue = value.getIntValue();
        if (longValue < Integer.MIN_VALUE || longValue > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("Config entry '" + key + "' is out of int range");
        }
        return (int) longValue;
    }

    private static Optional<ConfigurationEntry> findConfigurationEntry(
        com.platform.uop.proto.v1.MonitorDescriptor descriptor, String key) {
        return descriptor.getEntriesList().stream()
            .filter(e -> e.getKey().equals(key))
            .findFirst();
    }

    private static ConfigurationValue findConfigurationValue(
        com.platform.uop.proto.v1.MonitorDescriptor descriptor, String key) {
        return findConfigurationEntry(descriptor, key)
            .map(ConfigurationEntry::getValue)
            .orElse(null);
    }

    private static boolean matchesConfigType(ConfigEntry configEntry, ConfigurationEntry entry) {
        ConfigurationValue value = entry.getValue();
        if (value == null || value.getValueCase() == ConfigurationValue.ValueCase.VALUE_NOT_SET) {
            return false;
        }
        switch (configEntry.type()) {
            case STRING:
            case STRING_LIST:
                return value.getValueCase() == ConfigurationValue.ValueCase.STRING_VALUE;
            case INT:
                return value.getValueCase() == ConfigurationValue.ValueCase.INT_VALUE;
            case LONG:
                return value.getValueCase() == ConfigurationValue.ValueCase.INT_VALUE
                    || value.getValueCase() == ConfigurationValue.ValueCase.UINT_VALUE;
            case DOUBLE:
                return value.getValueCase() == ConfigurationValue.ValueCase.DOUBLE_VALUE;
            case BOOL:
                return value.getValueCase() == ConfigurationValue.ValueCase.BOOL_VALUE;
            default:
                return false;
        }
    }

    private static List<ConfigEntry> extractConfigEntryDefs() {
        List<ConfigEntry> defs = new ArrayList<>();
        for (ConfigEntries container : MemoryCollector.class.getAnnotationsByType(ConfigEntries.class)) {
            for (ConfigEntry def : container.value()) {
                defs.add(def);
            }
        }
        return defs;
    }

    private static final List<ConfigEntry> CONFIG_ENTRY_DEFS = extractConfigEntryDefs();
}
