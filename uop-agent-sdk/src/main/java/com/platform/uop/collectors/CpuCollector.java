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
import com.platform.uop.proto.v1.MonitorDescriptor;
import com.platform.uop.proto.v1.Observation;
import com.platform.uop.proto.v1.Value;
import com.platform.uop.proto.v1.ValueType;

import com.google.protobuf.util.Timestamps;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import oshi.SystemInfo;
import oshi.hardware.CentralProcessor;

@CollectorDefinition(
    id = "cpu",
    displayName = "CPU Usage",
    validationNote = ""
)
@ConfigEntries({
    @ConfigEntry(key = "collector.cpu.interval_seconds", type = ConfigType.INT,
        description = "Collection interval in seconds", defaultValue = "10", required = false)
})
@Component
public class CpuCollector implements Collector, CollectorConfigValidator {

    @MetricDefinition(
        name = "cpu.usage_percent",
        type = MetricType.METRIC_TYPE_GAUGE,
        valueType = ValueType.VALUE_TYPE_DOUBLE,
        unit = "percent",
        demandedContext = "core",
        groupByOptions = {"core"},
        defaultGroupBy = "core"
    )
    private static final MetricDescriptor CPU_USAGE_PERCENT = MetricDescriptor.newBuilder()
        .setName("cpu.usage_percent")
        .setDescription("CPU usage percentage")
        .setValueType(ValueType.VALUE_TYPE_DOUBLE)
        .setMetricType(MetricType.METRIC_TYPE_GAUGE)
        .setUnit("percent")
        .build();

    @MetricDefinition(
        name = "cpu.cores",
        type = MetricType.METRIC_TYPE_GAUGE,
        valueType = ValueType.VALUE_TYPE_INT64,
        unit = "count",
        demandedContext = "",
        groupByOptions = {},
        defaultGroupBy = ""
    )
    private static final MetricDescriptor CPU_CORES = MetricDescriptor.newBuilder()
        .setName("cpu.cores")
        .setDescription("Logical processor count")
        .setValueType(ValueType.VALUE_TYPE_INT64)
        .setMetricType(MetricType.METRIC_TYPE_GAUGE)
        .setUnit("count")
        .build();

    @MetricDefinition(
        name = "cpu.load_1m",
        type = MetricType.METRIC_TYPE_GAUGE,
        valueType = ValueType.VALUE_TYPE_DOUBLE,
        unit = "load",
        demandedContext = "",
        groupByOptions = {},
        defaultGroupBy = ""
    )
    private static final MetricDescriptor CPU_LOAD_1M = MetricDescriptor.newBuilder()
        .setName("cpu.load_1m")
        .setDescription("System load average over 1 minute")
        .setValueType(ValueType.VALUE_TYPE_DOUBLE)
        .setMetricType(MetricType.METRIC_TYPE_GAUGE)
        .setUnit("load")
        .build();

    @MetricDefinition(
        name = "cpu.load_5m",
        type = MetricType.METRIC_TYPE_GAUGE,
        valueType = ValueType.VALUE_TYPE_DOUBLE,
        unit = "load",
        demandedContext = "",
        groupByOptions = {},
        defaultGroupBy = ""
    )
    private static final MetricDescriptor CPU_LOAD_5M = MetricDescriptor.newBuilder()
        .setName("cpu.load_5m")
        .setDescription("System load average over 5 minutes")
        .setValueType(ValueType.VALUE_TYPE_DOUBLE)
        .setMetricType(MetricType.METRIC_TYPE_GAUGE)
        .setUnit("load")
        .build();

    @MetricDefinition(
        name = "cpu.load_15m",
        type = MetricType.METRIC_TYPE_GAUGE,
        valueType = ValueType.VALUE_TYPE_DOUBLE,
        unit = "load",
        demandedContext = "",
        groupByOptions = {},
        defaultGroupBy = ""
    )
    private static final MetricDescriptor CPU_LOAD_15M = MetricDescriptor.newBuilder()
        .setName("cpu.load_15m")
        .setDescription("System load average over 15 minutes")
        .setValueType(ValueType.VALUE_TYPE_DOUBLE)
        .setMetricType(MetricType.METRIC_TYPE_GAUGE)
        .setUnit("load")
        .build();

    private final SystemInfo systemInfo = new SystemInfo();
    private CpuConfig config;

    // Baselines for CPU load delta computation, initialized lazily on first collect().
    private long[] prevSystemCpuLoadTicks;
    private long[][] prevPerCoreCpuLoadTicks;

    @Override
    public String collectorId() {
        return "cpu";
    }

    @Override
    public List<MetricDescriptor> getDescriptors() {
        return List.of(CPU_USAGE_PERCENT, CPU_CORES, CPU_LOAD_1M, CPU_LOAD_5M, CPU_LOAD_15M);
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
                case INT -> {
                    if (value.getIntValue() <= 0) {
                        errors.add("Config entry '" + key + "' must be a positive integer");
                    }
                }
                default -> {
                    // STRING, STRING_LIST, LONG, DOUBLE, BOOL have no range constraints here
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
        return collector instanceof CpuCollector;
    }

    @Override
    public com.platform.uop.agent.sdk.CollectorConfig parseConfig(com.platform.uop.proto.v1.MonitorDescriptor descriptor) {
        int intervalSeconds = parseInt(descriptor, "collector.cpu.interval_seconds", 10);
        return new CpuConfig(intervalSeconds);
    }

    @Override
    public void initialize(com.platform.uop.agent.sdk.CollectorConfig config) {
        this.config = (CpuConfig) config;
    }

    @Override
    public List<Observation> collect() {
        List<Observation> observations = new ArrayList<>();
        CentralProcessor processor = systemInfo.getHardware().getProcessor();

        com.google.protobuf.Timestamp timestamp = Timestamps.fromMillis(System.currentTimeMillis());

        // Overall CPU usage (context core="all")
        long[] systemTicks = processor.getSystemCpuLoadTicks();
        double overallLoad = 0.0;
        if (prevSystemCpuLoadTicks != null) {
            overallLoad = processor.getSystemCpuLoadBetweenTicks(prevSystemCpuLoadTicks);
        }
        prevSystemCpuLoadTicks = systemTicks;
        double overallUsagePercent = clampPercent(overallLoad * 100.0);

        observations.add(Observation.newBuilder()
            .setMetric("cpu.usage_percent")
            .setValue(Value.newBuilder().setDoubleValue(overallUsagePercent).build())
            .setTimestamp(timestamp)
            .setContext(Context.newBuilder()
                .addEntries(KeyValue.newBuilder().setKey("core").setValue("all").build())
                .build())
            .build());

        // Per-core CPU usage (context core="0", "1", ...)
        long[][] perCoreTicks = processor.getProcessorCpuLoadTicks();
        double[] perCoreLoads = new double[0];
        if (prevPerCoreCpuLoadTicks != null) {
            perCoreLoads = processor.getProcessorCpuLoadBetweenTicks(prevPerCoreCpuLoadTicks);
        }
        prevPerCoreCpuLoadTicks = perCoreTicks;
        for (int i = 0; i < perCoreLoads.length; i++) {
            double coreUsagePercent = clampPercent(perCoreLoads[i] * 100.0);
            observations.add(Observation.newBuilder()
                .setMetric("cpu.usage_percent")
                .setValue(Value.newBuilder().setDoubleValue(coreUsagePercent).build())
                .setTimestamp(timestamp)
                .setContext(Context.newBuilder()
                    .addEntries(KeyValue.newBuilder().setKey("core").setValue(Integer.toString(i)).build())
                    .build())
                .build());
        }

        // Logical processor count
        int cores = processor.getLogicalProcessorCount();
        observations.add(Observation.newBuilder()
            .setMetric("cpu.cores")
            .setValue(Value.newBuilder().setIntValue(cores).build())
            .setTimestamp(timestamp)
            .setContext(Context.newBuilder().build())
            .build());

        // Load averages (1m, 5m, 15m)
        double[] loadAverage = new double[]{0.0, 0.0, 0.0};
        try {
            double[] systemLoadAverage = processor.getSystemLoadAverage(3);
            if (systemLoadAverage != null && systemLoadAverage.length >= 3) {
                loadAverage = new double[]{systemLoadAverage[0], systemLoadAverage[1], systemLoadAverage[2]};
            }
        } catch (Exception e) {
            // Load average is not supported on all platforms; default to 0.
        }

        observations.add(Observation.newBuilder()
            .setMetric("cpu.load_1m")
            .setValue(Value.newBuilder().setDoubleValue(loadAverage[0]).build())
            .setTimestamp(timestamp)
            .setContext(Context.newBuilder().build())
            .build());
        observations.add(Observation.newBuilder()
            .setMetric("cpu.load_5m")
            .setValue(Value.newBuilder().setDoubleValue(loadAverage[1]).build())
            .setTimestamp(timestamp)
            .setContext(Context.newBuilder().build())
            .build());
        observations.add(Observation.newBuilder()
            .setMetric("cpu.load_15m")
            .setValue(Value.newBuilder().setDoubleValue(loadAverage[2]).build())
            .setTimestamp(timestamp)
            .setContext(Context.newBuilder().build())
            .build());

        return observations;
    }

    public record CpuConfig(int intervalSeconds) implements com.platform.uop.agent.sdk.CollectorConfig {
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
        for (ConfigEntries container : CpuCollector.class.getAnnotationsByType(ConfigEntries.class)) {
            for (ConfigEntry def : container.value()) {
                defs.add(def);
            }
        }
        return defs;
    }

    private static final List<ConfigEntry> CONFIG_ENTRY_DEFS = extractConfigEntryDefs();

    private static double clampPercent(double value) {
        if (value < 0.0) return 0.0;
        if (value > 100.0) return 100.0;
        return value;
    }
}
