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
import oshi.hardware.HWDiskStore;
import oshi.hardware.HardwareAbstractionLayer;

@CollectorDefinition(
    id = "diskio",
    displayName = "Disk I/O",
    validationNote = ""
)
@ConfigEntries({
    @ConfigEntry(key = "collector.diskio.hidden_devices", type = ConfigType.STRING_LIST,
        description = "Comma-separated devices to hide", defaultValue = "", required = false),
    @ConfigEntry(key = "collector.diskio.interval_seconds", type = ConfigType.INT,
        description = "Collection interval in seconds", defaultValue = "10", required = false)
})
@Component
public class DiskIoCollector implements Collector, CollectorConfigValidator {

    @MetricDefinition(
        name = "diskio.read_bytes",
        type = MetricType.METRIC_TYPE_COUNTER,
        valueType = ValueType.VALUE_TYPE_INT64,
        unit = "bytes",
        demandedContext = "device",
        groupByOptions = {"device"},
        defaultGroupBy = "device"
    )
    private static final MetricDescriptor DISKIO_READ_BYTES = MetricDescriptor.newBuilder()
        .setName("diskio.read_bytes")
        .setDescription("Disk read bytes")
        .setValueType(ValueType.VALUE_TYPE_INT64)
        .setMetricType(MetricType.METRIC_TYPE_COUNTER)
        .setUnit("bytes")
        .build();

    @MetricDefinition(
        name = "diskio.write_bytes",
        type = MetricType.METRIC_TYPE_COUNTER,
        valueType = ValueType.VALUE_TYPE_INT64,
        unit = "bytes",
        demandedContext = "device",
        groupByOptions = {"device"},
        defaultGroupBy = "device"
    )
    private static final MetricDescriptor DISKIO_WRITE_BYTES = MetricDescriptor.newBuilder()
        .setName("diskio.write_bytes")
        .setDescription("Disk write bytes")
        .setValueType(ValueType.VALUE_TYPE_INT64)
        .setMetricType(MetricType.METRIC_TYPE_COUNTER)
        .setUnit("bytes")
        .build();

    @MetricDefinition(
        name = "diskio.read_ops",
        type = MetricType.METRIC_TYPE_COUNTER,
        valueType = ValueType.VALUE_TYPE_INT64,
        unit = "ops",
        demandedContext = "device",
        groupByOptions = {"device"},
        defaultGroupBy = "device"
    )
    private static final MetricDescriptor DISKIO_READ_OPS = MetricDescriptor.newBuilder()
        .setName("diskio.read_ops")
        .setDescription("Disk read operations")
        .setValueType(ValueType.VALUE_TYPE_INT64)
        .setMetricType(MetricType.METRIC_TYPE_COUNTER)
        .setUnit("ops")
        .build();

    @MetricDefinition(
        name = "diskio.write_ops",
        type = MetricType.METRIC_TYPE_COUNTER,
        valueType = ValueType.VALUE_TYPE_INT64,
        unit = "ops",
        demandedContext = "device",
        groupByOptions = {"device"},
        defaultGroupBy = "device"
    )
    private static final MetricDescriptor DISKIO_WRITE_OPS = MetricDescriptor.newBuilder()
        .setName("diskio.write_ops")
        .setDescription("Disk write operations")
        .setValueType(ValueType.VALUE_TYPE_INT64)
        .setMetricType(MetricType.METRIC_TYPE_COUNTER)
        .setUnit("ops")
        .build();

    @MetricDefinition(
        name = "diskio.read_time_ms",
        type = MetricType.METRIC_TYPE_COUNTER,
        valueType = ValueType.VALUE_TYPE_INT64,
        unit = "ms",
        demandedContext = "device",
        groupByOptions = {"device"},
        defaultGroupBy = "device"
    )
    private static final MetricDescriptor DISKIO_READ_TIME_MS = MetricDescriptor.newBuilder()
        .setName("diskio.read_time_ms")
        .setDescription("Disk read time in milliseconds")
        .setValueType(ValueType.VALUE_TYPE_INT64)
        .setMetricType(MetricType.METRIC_TYPE_COUNTER)
        .setUnit("ms")
        .build();

    @MetricDefinition(
        name = "diskio.write_time_ms",
        type = MetricType.METRIC_TYPE_COUNTER,
        valueType = ValueType.VALUE_TYPE_INT64,
        unit = "ms",
        demandedContext = "device",
        groupByOptions = {"device"},
        defaultGroupBy = "device"
    )
    private static final MetricDescriptor DISKIO_WRITE_TIME_MS = MetricDescriptor.newBuilder()
        .setName("diskio.write_time_ms")
        .setDescription("Disk write time in milliseconds")
        .setValueType(ValueType.VALUE_TYPE_INT64)
        .setMetricType(MetricType.METRIC_TYPE_COUNTER)
        .setUnit("ms")
        .build();

    private final SystemInfo systemInfo = new SystemInfo();
    private DiskIoConfig config;

    @Override
    public String collectorId() {
        return "diskio";
    }

    @Override
    public List<MetricDescriptor> getDescriptors() {
        return List.of(
            DISKIO_READ_BYTES,
            DISKIO_WRITE_BYTES,
            DISKIO_READ_OPS,
            DISKIO_WRITE_OPS,
            DISKIO_READ_TIME_MS,
            DISKIO_WRITE_TIME_MS);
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
                    // STRING_LIST has no range constraints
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
        return collector instanceof DiskIoCollector;
    }

    @Override
    public com.platform.uop.agent.sdk.CollectorConfig parseConfig(com.platform.uop.proto.v1.MonitorDescriptor descriptor) {
        Set<String> hiddenDevices = parseStringList(descriptor, "collector.diskio.hidden_devices");
        int intervalSeconds = parseInt(descriptor, "collector.diskio.interval_seconds", 10);

        return new DiskIoConfig(hiddenDevices, intervalSeconds);
    }

    @Override
    public void initialize(com.platform.uop.agent.sdk.CollectorConfig config) {
        this.config = (DiskIoConfig) config;
    }

    @Override
    public List<Observation> collect() {
        List<Observation> observations = new ArrayList<>();
        HardwareAbstractionLayer hardware = systemInfo.getHardware();
        List<HWDiskStore> diskStores = hardware.getDiskStores();

        com.google.protobuf.Timestamp timestamp = Timestamps.fromMillis(System.currentTimeMillis());

        for (HWDiskStore diskStore : diskStores) {
            String device = diskStore.getName();

            // Filter hidden devices
            if (config != null && config.hiddenDevices().contains(device)) {
                continue;
            }

            long readBytes = diskStore.getReadBytes();
            long writeBytes = diskStore.getWriteBytes();
            long readOps = diskStore.getReads();
            long writeOps = diskStore.getWrites();
            // This oshi build exposes a combined transfer time rather than separate
            // read/write time, so both time metrics use getTransferTime().
            long transferTimeMs = diskStore.getTransferTime();

            Context context = Context.newBuilder()
                .addEntries(KeyValue.newBuilder().setKey("device").setValue(device).build())
                .build();

            // diskio.read_bytes
            observations.add(Observation.newBuilder()
                .setMetric("diskio.read_bytes")
                .setValue(Value.newBuilder().setIntValue(readBytes).build())
                .setTimestamp(timestamp)
                .setContext(context)
                .build());

            // diskio.write_bytes
            observations.add(Observation.newBuilder()
                .setMetric("diskio.write_bytes")
                .setValue(Value.newBuilder().setIntValue(writeBytes).build())
                .setTimestamp(timestamp)
                .setContext(context)
                .build());

            // diskio.read_ops
            observations.add(Observation.newBuilder()
                .setMetric("diskio.read_ops")
                .setValue(Value.newBuilder().setIntValue(readOps).build())
                .setTimestamp(timestamp)
                .setContext(context)
                .build());

            // diskio.write_ops
            observations.add(Observation.newBuilder()
                .setMetric("diskio.write_ops")
                .setValue(Value.newBuilder().setIntValue(writeOps).build())
                .setTimestamp(timestamp)
                .setContext(context)
                .build());

            // diskio.read_time_ms
            observations.add(Observation.newBuilder()
                .setMetric("diskio.read_time_ms")
                .setValue(Value.newBuilder().setIntValue(transferTimeMs).build())
                .setTimestamp(timestamp)
                .setContext(context)
                .build());

            // diskio.write_time_ms
            observations.add(Observation.newBuilder()
                .setMetric("diskio.write_time_ms")
                .setValue(Value.newBuilder().setIntValue(transferTimeMs).build())
                .setTimestamp(timestamp)
                .setContext(context)
                .build());
        }

        return observations;
    }

    public record DiskIoConfig(
        Set<String> hiddenDevices,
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
        for (ConfigEntries container : DiskIoCollector.class.getAnnotationsByType(ConfigEntries.class)) {
            for (ConfigEntry def : container.value()) {
                defs.add(def);
            }
        }
        return defs;
    }

    private static final List<ConfigEntry> CONFIG_ENTRY_DEFS = extractConfigEntryDefs();
}
