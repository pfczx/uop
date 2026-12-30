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
import java.util.Set;
import java.util.stream.Collectors;

import oshi.SystemInfo;
import oshi.hardware.HardwareAbstractionLayer;
import oshi.hardware.NetworkIF;

@CollectorDefinition(
    id = "network",
    displayName = "Network IO",
    validationNote = ""
)
@ConfigEntries({
    @ConfigEntry(key = "collector.network.hidden_interfaces", type = ConfigType.STRING_LIST,
        description = "Comma-separated interfaces to hide", defaultValue = "", required = false),
    @ConfigEntry(key = "collector.network.interval_seconds", type = ConfigType.INT,
        description = "Collection interval in seconds", defaultValue = "10", required = false)
})
@Component
public class NetworkCollector implements Collector, CollectorConfigValidator {

    @MetricDefinition(
        name = "network.bytes_sent",
        type = MetricType.METRIC_TYPE_COUNTER,
        valueType = ValueType.VALUE_TYPE_INT64,
        unit = "bytes",
        demandedContext = "interface",
        groupByOptions = {"interface"},
        defaultGroupBy = "interface"
    )
    private static final MetricDescriptor NETWORK_BYTES_SENT = MetricDescriptor.newBuilder()
        .setName("network.bytes_sent")
        .setDescription("Bytes sent on interface")
        .setValueType(ValueType.VALUE_TYPE_INT64)
        .setMetricType(MetricType.METRIC_TYPE_COUNTER)
        .setUnit("bytes")
        .build();

    @MetricDefinition(
        name = "network.bytes_recv",
        type = MetricType.METRIC_TYPE_COUNTER,
        valueType = ValueType.VALUE_TYPE_INT64,
        unit = "bytes",
        demandedContext = "interface",
        groupByOptions = {"interface"},
        defaultGroupBy = "interface"
    )
    private static final MetricDescriptor NETWORK_BYTES_RECV = MetricDescriptor.newBuilder()
        .setName("network.bytes_recv")
        .setDescription("Bytes received on interface")
        .setValueType(ValueType.VALUE_TYPE_INT64)
        .setMetricType(MetricType.METRIC_TYPE_COUNTER)
        .setUnit("bytes")
        .build();

    @MetricDefinition(
        name = "network.packets_sent",
        type = MetricType.METRIC_TYPE_COUNTER,
        valueType = ValueType.VALUE_TYPE_INT64,
        unit = "packets",
        demandedContext = "interface",
        groupByOptions = {"interface"},
        defaultGroupBy = "interface"
    )
    private static final MetricDescriptor NETWORK_PACKETS_SENT = MetricDescriptor.newBuilder()
        .setName("network.packets_sent")
        .setDescription("Packets sent on interface")
        .setValueType(ValueType.VALUE_TYPE_INT64)
        .setMetricType(MetricType.METRIC_TYPE_COUNTER)
        .setUnit("packets")
        .build();

    @MetricDefinition(
        name = "network.packets_recv",
        type = MetricType.METRIC_TYPE_COUNTER,
        valueType = ValueType.VALUE_TYPE_INT64,
        unit = "packets",
        demandedContext = "interface",
        groupByOptions = {"interface"},
        defaultGroupBy = "interface"
    )
    private static final MetricDescriptor NETWORK_PACKETS_RECV = MetricDescriptor.newBuilder()
        .setName("network.packets_recv")
        .setDescription("Packets received on interface")
        .setValueType(ValueType.VALUE_TYPE_INT64)
        .setMetricType(MetricType.METRIC_TYPE_COUNTER)
        .setUnit("packets")
        .build();

    @MetricDefinition(
        name = "network.errors",
        type = MetricType.METRIC_TYPE_COUNTER,
        valueType = ValueType.VALUE_TYPE_INT64,
        unit = "errors",
        demandedContext = "interface",
        groupByOptions = {"interface"},
        defaultGroupBy = "interface"
    )
    private static final MetricDescriptor NETWORK_ERRORS = MetricDescriptor.newBuilder()
        .setName("network.errors")
        .setDescription("Error packets on interface")
        .setValueType(ValueType.VALUE_TYPE_INT64)
        .setMetricType(MetricType.METRIC_TYPE_COUNTER)
        .setUnit("errors")
        .build();

    @MetricDefinition(
        name = "network.drops",
        type = MetricType.METRIC_TYPE_COUNTER,
        valueType = ValueType.VALUE_TYPE_INT64,
        unit = "drops",
        demandedContext = "interface",
        groupByOptions = {"interface"},
        defaultGroupBy = "interface"
    )
    private static final MetricDescriptor NETWORK_DROPS = MetricDescriptor.newBuilder()
        .setName("network.drops")
        .setDescription("Dropped packets on interface")
        .setValueType(ValueType.VALUE_TYPE_INT64)
        .setMetricType(MetricType.METRIC_TYPE_COUNTER)
        .setUnit("drops")
        .build();

    private final SystemInfo systemInfo = new SystemInfo();
    private NetworkConfig config;

    @Override
    public String collectorId() {
        return "network";
    }

    @Override
    public List<MetricDescriptor> getDescriptors() {
        return List.of(NETWORK_BYTES_SENT, NETWORK_BYTES_RECV, NETWORK_PACKETS_SENT,
            NETWORK_PACKETS_RECV, NETWORK_ERRORS, NETWORK_DROPS);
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
        return collector instanceof NetworkCollector;
    }

    @Override
    public com.platform.uop.agent.sdk.CollectorConfig parseConfig(com.platform.uop.proto.v1.MonitorDescriptor descriptor) {
        Set<String> hiddenInterfaces = parseStringList(descriptor, "collector.network.hidden_interfaces");
        int intervalSeconds = parseInt(descriptor, "collector.network.interval_seconds", 10);

        return new NetworkConfig(hiddenInterfaces, intervalSeconds);
    }

    @Override
    public void initialize(com.platform.uop.agent.sdk.CollectorConfig config) {
        this.config = (NetworkConfig) config;
    }

    @Override
    public List<Observation> collect() {
        List<Observation> observations = new ArrayList<>();
        HardwareAbstractionLayer hal = systemInfo.getHardware();
        List<NetworkIF> ifs = hal.getNetworkIFs();

        com.google.protobuf.Timestamp timestamp = Timestamps.fromMillis(System.currentTimeMillis());

        for (NetworkIF iface : ifs) {
            String name = iface.getName();

            // Filter hidden interfaces
            if (config != null && config.hiddenInterfaces().contains(name)) {
                continue;
            }

            long bytesSent = iface.getBytesSent();
            long bytesRecv = iface.getBytesRecv();
            long packetsSent = iface.getPacketsSent();
            long packetsRecv = iface.getPacketsRecv();
            long inErrors = iface.getInErrors();
            long outErrors = iface.getOutErrors();
            long inDrops = iface.getInDrops();

            Context context = Context.newBuilder()
                .addEntries(KeyValue.newBuilder().setKey("interface").setValue(name).build())
                .build();

            // network.bytes_sent
            observations.add(Observation.newBuilder()
                .setMetric("network.bytes_sent")
                .setValue(Value.newBuilder().setIntValue(bytesSent).build())
                .setTimestamp(timestamp)
                .setContext(context)
                .build());

            // network.bytes_recv
            observations.add(Observation.newBuilder()
                .setMetric("network.bytes_recv")
                .setValue(Value.newBuilder().setIntValue(bytesRecv).build())
                .setTimestamp(timestamp)
                .setContext(context)
                .build());

            // network.packets_sent
            observations.add(Observation.newBuilder()
                .setMetric("network.packets_sent")
                .setValue(Value.newBuilder().setIntValue(packetsSent).build())
                .setTimestamp(timestamp)
                .setContext(context)
                .build());

            // network.packets_recv
            observations.add(Observation.newBuilder()
                .setMetric("network.packets_recv")
                .setValue(Value.newBuilder().setIntValue(packetsRecv).build())
                .setTimestamp(timestamp)
                .setContext(context)
                .build());

            // network.errors
            observations.add(Observation.newBuilder()
                .setMetric("network.errors")
                .setValue(Value.newBuilder().setIntValue(inErrors + outErrors).build())
                .setTimestamp(timestamp)
                .setContext(context)
                .build());

            // network.drops
            observations.add(Observation.newBuilder()
                .setMetric("network.drops")
                .setValue(Value.newBuilder().setIntValue(inDrops).build())
                .setTimestamp(timestamp)
                .setContext(context)
                .build());
        }

        return observations;
    }

    public record NetworkConfig(
        Set<String> hiddenInterfaces,
        int intervalSeconds
    ) implements CollectorConfig {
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
        for (ConfigEntries container : NetworkCollector.class.getAnnotationsByType(ConfigEntries.class)) {
            for (ConfigEntry def : container.value()) {
                defs.add(def);
            }
        }
        return defs;
    }

    private static final List<ConfigEntry> CONFIG_ENTRY_DEFS = extractConfigEntryDefs();
}
