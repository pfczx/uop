package com.platform.uop.collectors;

import com.platform.uop.agent.sdk.Collector;
import com.platform.uop.agent.sdk.CollectorConfig;
import com.platform.uop.agent.sdk.CollectorConfigValidator;
import com.platform.uop.agent.sdk.annotations.CollectorDefinition;
import com.platform.uop.agent.sdk.annotations.ConfigEntries;
import com.platform.uop.agent.sdk.annotations.ConfigEntry;
import com.platform.uop.agent.sdk.annotations.ConfigType;
import com.platform.uop.agent.sdk.annotations.MetricDefinition;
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
import java.util.Set;
import java.util.stream.Collectors;

import oshi.SystemInfo;
import oshi.software.os.FileSystem;
import oshi.software.os.OSFileStore;
import oshi.software.os.OperatingSystem;

import com.google.protobuf.util.Timestamps;

import java.util.ArrayList;
import java.util.List;

@CollectorDefinition(
    id = "disk",
    displayName = "Disk Usage",
    validationNote = ""
)
@ConfigEntries({
    @ConfigEntry(key = "collector.disk.hidden_mounts", type = ConfigType.STRING_LIST,
        description = "Comma-separated mounts to hide from UI", defaultValue = "", required = false),
    @ConfigEntry(key = "collector.disk.hidden_devices", type = ConfigType.STRING_LIST,
        description = "Comma-separated devices to hide from UI", defaultValue = "", required = false),
    @ConfigEntry(key = "collector.disk.min_free_percent", type = ConfigType.DOUBLE,
        description = "Alert threshold: minimum free percent", defaultValue = "5.0", required = false),
    @ConfigEntry(key = "collector.disk.interval_seconds", type = ConfigType.INT,
        description = "Collection interval in seconds", defaultValue = "10", required = false)
})
@Component
public class DiskCollector implements Collector, CollectorConfigValidator {

    @MetricDefinition(
        name = "disk.usage_percent",
        type = MetricType.METRIC_TYPE_GAUGE,
        valueType = ValueType.VALUE_TYPE_DOUBLE,
        unit = "percent",
        demandedContext = "mount,device,fstype",
        groupByOptions = {"mount", "device"},
        defaultGroupBy = "mount"
    )
    private static final MetricDescriptor DISK_USAGE = MetricDescriptor.newBuilder()
        .setName("disk.usage_percent")
        .setDescription("Disk usage percentage")
        .setValueType(ValueType.VALUE_TYPE_DOUBLE)
        .setMetricType(MetricType.METRIC_TYPE_GAUGE)
        .setUnit("percent")
        .build();

    @MetricDefinition(
        name = "disk.free_bytes",
        type = MetricType.METRIC_TYPE_GAUGE,
        valueType = ValueType.VALUE_TYPE_INT64,
        unit = "bytes",
        demandedContext = "mount,device,fstype",
        groupByOptions = {"mount", "device"},
        defaultGroupBy = "mount"
    )
    private static final MetricDescriptor DISK_FREE = MetricDescriptor.newBuilder()
        .setName("disk.free_bytes")
        .setDescription("Free disk space in bytes")
        .setValueType(ValueType.VALUE_TYPE_INT64)
        .setMetricType(MetricType.METRIC_TYPE_GAUGE)
        .setUnit("bytes")
        .build();

    @MetricDefinition(
        name = "disk.total_bytes",
        type = MetricType.METRIC_TYPE_GAUGE,
        valueType = ValueType.VALUE_TYPE_INT64,
        unit = "bytes",
        demandedContext = "mount,device,fstype",
        groupByOptions = {"mount", "device"},
        defaultGroupBy = "mount"
    )
    private static final MetricDescriptor DISK_TOTAL = MetricDescriptor.newBuilder()
        .setName("disk.total_bytes")
        .setDescription("Total disk space in bytes")
        .setValueType(ValueType.VALUE_TYPE_INT64)
        .setMetricType(MetricType.METRIC_TYPE_GAUGE)
        .setUnit("bytes")
        .build();

    private final SystemInfo systemInfo = new SystemInfo();
    private DiskConfig config;

    @Override
    public String collectorId() {
        return "disk";
    }

    @Override
    public List<MetricDescriptor> getDescriptors() {
        return List.of(DISK_USAGE, DISK_FREE, DISK_TOTAL);
    }

    @Override
    public List<String> validateConfig(com.platform.uop.proto.v1.MonitorDescriptor descriptor) {
        return List.of();
    }

    @Override
    public boolean supports(Collector collector) {
        return collector instanceof DiskCollector;
    }

    @Override
    public com.platform.uop.agent.sdk.CollectorConfig parseConfig(com.platform.uop.proto.v1.MonitorDescriptor descriptor) {
        Set<String> hiddenMounts = parseStringList(descriptor, "collector.disk.hidden_mounts");
        Set<String> hiddenDevices = parseStringList(descriptor, "collector.disk.hidden_devices");
        double minFreePercent = parseDouble(descriptor, "collector.disk.min_free_percent", 5.0);
        int intervalSeconds = parseInt(descriptor, "collector.disk.interval_seconds", 10);

        return new DiskConfig(hiddenMounts, hiddenDevices, minFreePercent, Duration.ofSeconds(intervalSeconds));
    }

    @Override
    public void initialize(com.platform.uop.agent.sdk.CollectorConfig config) {
        this.config = (DiskConfig) config;
    }

    @Override
    public List<Observation> collect() {
        List<Observation> observations = new ArrayList<>();
        OperatingSystem os = systemInfo.getOperatingSystem();
        FileSystem fileSystem = os.getFileSystem();

        com.google.protobuf.Timestamp timestamp = Timestamps.fromMillis(System.currentTimeMillis());

        for (oshi.software.os.OSFileStore store : systemInfo.getOperatingSystem().getFileSystem().getFileStores()) {
            String mount = store.getMount();
            String device = store.getName();
            String fstype = store.getType();
            long total = store.getTotalSpace();
            long free = store.getUsableSpace();
            long used = total - free;
            double usagePercent = total > 0 ? (double) (total - free) / total * 100.0 : 0.0;

            // Filter hidden mounts
            if (config != null && config.hiddenMounts().contains(mount)) {
                continue;
            }
            // Filter hidden devices
            if (config != null && config.hiddenDevices().contains(device)) {
                continue;
            }

            // disk.usage_percent
            observations.add(Observation.newBuilder()
                .setMetric("disk.usage_percent")
                .setValue(Value.newBuilder().setDoubleValue(usagePercent).build())
                .setTimestamp(timestamp)
                .setContext(Context.newBuilder()
                    .addEntries(KeyValue.newBuilder().setKey("mount").setValue(mount).build())
                    .addEntries(KeyValue.newBuilder().setKey("device").setValue(device).build())
                    .addEntries(KeyValue.newBuilder().setKey("fstype").setValue(fstype).build())
                    .build())
                .build());

            // disk.free_bytes
            observations.add(Observation.newBuilder()
                .setMetric("disk.free_bytes")
                .setValue(Value.newBuilder().setIntValue(free).build())
                .setTimestamp(timestamp)
                .setContext(Context.newBuilder()
                    .addEntries(KeyValue.newBuilder().setKey("mount").setValue(mount).build())
                    .addEntries(KeyValue.newBuilder().setKey("device").setValue(device).build())
                    .addEntries(KeyValue.newBuilder().setKey("fstype").setValue(fstype).build())
                    .build())
                .build());

            // disk.total_bytes
            observations.add(Observation.newBuilder()
                .setMetric("disk.total_bytes")
                .setValue(Value.newBuilder().setIntValue(total).build())
                .setTimestamp(timestamp)
                .setContext(Context.newBuilder()
                    .addEntries(KeyValue.newBuilder().setKey("mount").setValue(mount).build())
                    .addEntries(KeyValue.newBuilder().setKey("device").setValue(device).build())
                    .addEntries(KeyValue.newBuilder().setKey("fstype").setValue(fstype).build())
                    .build())
                .build());
        }

        return observations;
    }

    public record DiskConfig(
        Set<String> hiddenMounts,
        Set<String> hiddenDevices,
        double minFreePercent,
        Duration interval
    ) implements com.platform.uop.agent.sdk.CollectorConfig {}

    private static Set<String> parseStringList(com.platform.uop.proto.v1.MonitorDescriptor descriptor, String key) {
        String value = descriptor.getEntriesList().stream()
            .filter(e -> e.getKey().equals(key))
            .findFirst()
            .map(e -> e.getValue().getStringValue())
            .orElse("");
        if (value.isBlank()) return Set.of();
        return java.util.Arrays.stream(value.split(","))
            .map(String::trim)
            .filter(s -> !s.isEmpty())
            .collect(Collectors.toSet());
    }

    private static double parseDouble(com.platform.uop.proto.v1.MonitorDescriptor descriptor, String key, double defaultValue) {
        return descriptor.getEntriesList().stream()
            .filter(e -> e.getKey().equals(key))
            .findFirst()
            .map(e -> e.getValue().getDoubleValue())
            .orElse(defaultValue);
    }

    private static int parseInt(com.platform.uop.proto.v1.MonitorDescriptor descriptor, String key, int defaultValue) {
        return descriptor.getEntriesList().stream()
            .filter(e -> e.getKey().equals(key))
            .findFirst()
            .map(e -> (int) e.getValue().getIntValue())
            .orElse(defaultValue);
    }
}