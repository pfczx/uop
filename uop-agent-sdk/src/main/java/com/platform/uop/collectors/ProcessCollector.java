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
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import oshi.SystemInfo;
import oshi.software.os.OperatingSystem;
import oshi.software.os.OSProcess;

@CollectorDefinition(
    id = "process",
    displayName = "Process Metrics",
    validationNote = ""
)
@ConfigEntries({
    @ConfigEntry(key = "collector.process.name_contains", type = ConfigType.STRING,
        description = "Filter processes whose name contains this string", defaultValue = "", required = false),
    @ConfigEntry(key = "collector.process.pid_list", type = ConfigType.STRING_LIST,
        description = "Comma-separated PIDs to monitor (optional)", defaultValue = "", required = false),
    @ConfigEntry(key = "collector.process.max_processes", type = ConfigType.INT,
        description = "Max processes to report", defaultValue = "50", required = false),
    @ConfigEntry(key = "collector.process.interval_seconds", type = ConfigType.INT,
        description = "Collection interval in seconds", defaultValue = "10", required = false)
})
@Component
public class ProcessCollector implements Collector, CollectorConfigValidator {

    @MetricDefinition(
        name = "process.cpu_percent",
        type = MetricType.METRIC_TYPE_GAUGE,
        valueType = ValueType.VALUE_TYPE_DOUBLE,
        unit = "percent",
        demandedContext = "pid,name,cmdline,user",
        groupByOptions = {"pid", "name"},
        defaultGroupBy = "pid,name"
    )
    private static final MetricDescriptor PROCESS_CPU_PERCENT = MetricDescriptor.newBuilder()
        .setName("process.cpu_percent")
        .setDescription("Process CPU usage percentage")
        .setValueType(ValueType.VALUE_TYPE_DOUBLE)
        .setMetricType(MetricType.METRIC_TYPE_GAUGE)
        .setUnit("percent")
        .build();

    @MetricDefinition(
        name = "process.memory_percent",
        type = MetricType.METRIC_TYPE_GAUGE,
        valueType = ValueType.VALUE_TYPE_DOUBLE,
        unit = "percent",
        demandedContext = "pid,name,cmdline,user",
        groupByOptions = {"pid", "name"},
        defaultGroupBy = "pid,name"
    )
    private static final MetricDescriptor PROCESS_MEMORY_PERCENT = MetricDescriptor.newBuilder()
        .setName("process.memory_percent")
        .setDescription("Process memory usage percentage")
        .setValueType(ValueType.VALUE_TYPE_DOUBLE)
        .setMetricType(MetricType.METRIC_TYPE_GAUGE)
        .setUnit("percent")
        .build();

    @MetricDefinition(
        name = "process.rss_bytes",
        type = MetricType.METRIC_TYPE_GAUGE,
        valueType = ValueType.VALUE_TYPE_INT64,
        unit = "bytes",
        demandedContext = "pid,name,cmdline,user",
        groupByOptions = {"pid", "name"},
        defaultGroupBy = "pid,name"
    )
    private static final MetricDescriptor PROCESS_RSS_BYTES = MetricDescriptor.newBuilder()
        .setName("process.rss_bytes")
        .setDescription("Process resident set size in bytes")
        .setValueType(ValueType.VALUE_TYPE_INT64)
        .setMetricType(MetricType.METRIC_TYPE_GAUGE)
        .setUnit("bytes")
        .build();

    @MetricDefinition(
        name = "process.threads",
        type = MetricType.METRIC_TYPE_GAUGE,
        valueType = ValueType.VALUE_TYPE_INT64,
        unit = "count",
        demandedContext = "pid,name,cmdline,user",
        groupByOptions = {"pid", "name"},
        defaultGroupBy = "pid,name"
    )
    private static final MetricDescriptor PROCESS_THREADS = MetricDescriptor.newBuilder()
        .setName("process.threads")
        .setDescription("Process thread count")
        .setValueType(ValueType.VALUE_TYPE_INT64)
        .setMetricType(MetricType.METRIC_TYPE_GAUGE)
        .setUnit("count")
        .build();

    @MetricDefinition(
        name = "process.fds",
        type = MetricType.METRIC_TYPE_GAUGE,
        valueType = ValueType.VALUE_TYPE_INT64,
        unit = "count",
        demandedContext = "pid,name,cmdline,user",
        groupByOptions = {"pid", "name"},
        defaultGroupBy = "pid,name"
    )
    private static final MetricDescriptor PROCESS_FDS = MetricDescriptor.newBuilder()
        .setName("process.fds")
        .setDescription("Process open file descriptor count")
        .setValueType(ValueType.VALUE_TYPE_INT64)
        .setMetricType(MetricType.METRIC_TYPE_GAUGE)
        .setUnit("count")
        .build();

    @MetricDefinition(
        name = "process.uptime",
        type = MetricType.METRIC_TYPE_GAUGE,
        valueType = ValueType.VALUE_TYPE_INT64,
        unit = "seconds",
        demandedContext = "pid,name,cmdline,user",
        groupByOptions = {"pid", "name"},
        defaultGroupBy = "pid,name"
    )
    private static final MetricDescriptor PROCESS_UPTIME = MetricDescriptor.newBuilder()
        .setName("process.uptime")
        .setDescription("Process uptime in seconds")
        .setValueType(ValueType.VALUE_TYPE_INT64)
        .setMetricType(MetricType.METRIC_TYPE_GAUGE)
        .setUnit("seconds")
        .build();

    private final SystemInfo systemInfo = new SystemInfo();
    private ProcessConfig config;

    @Override
    public String collectorId() {
        return "process";
    }

    @Override
    public List<MetricDescriptor> getDescriptors() {
        return List.of(PROCESS_CPU_PERCENT, PROCESS_MEMORY_PERCENT, PROCESS_RSS_BYTES,
            PROCESS_THREADS, PROCESS_FDS, PROCESS_UPTIME);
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
                    // STRING and STRING_LIST have no range constraints
                }
            }
        }

        // At least one of name_contains or pid_list must be set
        if (!isConfigStringSet(descriptor, "collector.process.name_contains")
            && !isConfigStringSet(descriptor, "collector.process.pid_list")) {
            errors.add("ProcessCollector requires name_contains or pid_list");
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
        return collector instanceof ProcessCollector;
    }

    @Override
    public com.platform.uop.agent.sdk.CollectorConfig parseConfig(com.platform.uop.proto.v1.MonitorDescriptor descriptor) {
        String nameContains = parseString(descriptor, "collector.process.name_contains", "");
        Set<String> pidList = parseStringList(descriptor, "collector.process.pid_list");
        int maxProcesses = parseInt(descriptor, "collector.process.max_processes", 50);
        int intervalSeconds = parseInt(descriptor, "collector.process.interval_seconds", 10);

        return new ProcessConfig(nameContains, pidList, maxProcesses, intervalSeconds);
    }

    @Override
    public void initialize(com.platform.uop.agent.sdk.CollectorConfig config) {
        this.config = (ProcessConfig) config;
    }

    @Override
    public List<Observation> collect() {
        List<Observation> observations = new ArrayList<>();
        OperatingSystem os = systemInfo.getOperatingSystem();
        int maxProcesses = config != null ? config.maxProcesses() : 50;
        List<OSProcess> processes = os.getProcesses(p -> true,
            Comparator.comparingInt(OSProcess::getProcessID), maxProcesses);

        long totalMemory = systemInfo.getHardware().getMemory().getTotal();

        com.google.protobuf.Timestamp timestamp = Timestamps.fromMillis(System.currentTimeMillis());

        for (OSProcess process : processes) {
            int pid = process.getProcessID();
            String name = process.getName();
            String cmdline = process.getCommandLine();
            String user = process.getUser();

            // Filter by name_contains
            if (config != null && config.nameContains() != null && !config.nameContains().isBlank()
                && (name == null || !name.contains(config.nameContains()))) {
                continue;
            }
            // Filter by pid_list
            if (config != null && !config.pidList().isEmpty() && !config.pidList().contains(String.valueOf(pid))) {
                continue;
            }

            Context context = Context.newBuilder()
                .addEntries(KeyValue.newBuilder().setKey("pid").setValue(String.valueOf(pid)).build())
                .addEntries(KeyValue.newBuilder().setKey("name").setValue(name != null ? name : "").build())
                .addEntries(KeyValue.newBuilder().setKey("cmdline").setValue(cmdline != null ? cmdline : "").build())
                .addEntries(KeyValue.newBuilder().setKey("user").setValue(user != null ? user : "").build())
                .build();

            long rssBytes = process.getResidentSetSize();
            double memoryPercent = totalMemory > 0 ? (double) rssBytes / totalMemory * 100.0 : 0.0;

            // process.cpu_percent
            observations.add(Observation.newBuilder()
                .setMetric("process.cpu_percent")
                .setValue(Value.newBuilder().setDoubleValue(process.getProcessCpuLoadCumulative() * 100.0).build())
                .setTimestamp(timestamp)
                .setContext(context)
                .build());

            // process.memory_percent
            observations.add(Observation.newBuilder()
                .setMetric("process.memory_percent")
                .setValue(Value.newBuilder().setDoubleValue(memoryPercent).build())
                .setTimestamp(timestamp)
                .setContext(context)
                .build());

            // process.rss_bytes
            observations.add(Observation.newBuilder()
                .setMetric("process.rss_bytes")
                .setValue(Value.newBuilder().setIntValue(rssBytes).build())
                .setTimestamp(timestamp)
                .setContext(context)
                .build());

            // process.threads
            observations.add(Observation.newBuilder()
                .setMetric("process.threads")
                .setValue(Value.newBuilder().setIntValue(process.getThreadCount()).build())
                .setTimestamp(timestamp)
                .setContext(context)
                .build());

            // process.fds
            observations.add(Observation.newBuilder()
                .setMetric("process.fds")
                .setValue(Value.newBuilder().setIntValue(process.getOpenFiles()).build())
                .setTimestamp(timestamp)
                .setContext(context)
                .build());

            // process.uptime (OSHI reports uptime in milliseconds)
            observations.add(Observation.newBuilder()
                .setMetric("process.uptime")
                .setValue(Value.newBuilder().setIntValue(process.getUpTime() / 1000).build())
                .setTimestamp(timestamp)
                .setContext(context)
                .build());
        }

        return observations;
    }

    public record ProcessConfig(
        String nameContains,
        Set<String> pidList,
        int maxProcesses,
        int intervalSeconds
    ) implements com.platform.uop.agent.sdk.CollectorConfig {
        @Override
        public Duration interval() {
            return Duration.ofSeconds(intervalSeconds);
        }
    }

    private static Set<String> parseStringList(com.platform.uop.proto.v1.MonitorDescriptor descriptor, String key) {
        ConfigurationValue value = findConfigurationValue(descriptor, key);
        if (value == null) return Set.of();
        if (value.getValueCase() != ConfigurationValue.ValueCase.STRING_VALUE) {
            throw new IllegalArgumentException("Config entry '" + key + "' must be a string");
        }
        String raw = value.getStringValue();
        if (raw.isBlank()) return Set.of();
        return java.util.Arrays.stream(raw.split(","))
            .map(String::trim)
            .filter(s -> !s.isEmpty())
            .collect(Collectors.toSet());
    }

    private static String parseString(com.platform.uop.proto.v1.MonitorDescriptor descriptor, String key, String defaultValue) {
        ConfigurationValue value = findConfigurationValue(descriptor, key);
        if (value == null) return defaultValue;
        if (value.getValueCase() != ConfigurationValue.ValueCase.STRING_VALUE) {
            throw new IllegalArgumentException("Config entry '" + key + "' must be a string");
        }
        return value.getStringValue();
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

    private static boolean isConfigStringSet(
        com.platform.uop.proto.v1.MonitorDescriptor descriptor, String key) {
        ConfigurationValue value = findConfigurationValue(descriptor, key);
        return value != null
            && value.getValueCase() == ConfigurationValue.ValueCase.STRING_VALUE
            && !value.getStringValue().isBlank();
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
        for (ConfigEntries container : ProcessCollector.class.getAnnotationsByType(ConfigEntries.class)) {
            for (ConfigEntry def : container.value()) {
                defs.add(def);
            }
        }
        return defs;
    }

    private static final List<ConfigEntry> CONFIG_ENTRY_DEFS = extractConfigEntryDefs();
}
