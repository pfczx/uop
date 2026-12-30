package com.platform.uop.collectors;

import com.platform.uop.agent.sdk.Collector;
import com.platform.uop.agent.sdk.CollectorConfig;
import com.platform.uop.proto.v1.ConfigurationEntry;
import com.platform.uop.proto.v1.ConfigurationValue;
import com.platform.uop.proto.v1.KeyValue;
import com.platform.uop.proto.v1.MetricDescriptor;
import com.platform.uop.proto.v1.MetricType;
import com.platform.uop.proto.v1.MonitorDescriptor;
import com.platform.uop.proto.v1.Observation;
import com.platform.uop.proto.v1.ValueType;
import oshi.SystemInfo;
import oshi.hardware.NetworkIF;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

class NetworkCollectorTest {

    private NetworkCollector networkCollector;

    @BeforeEach
    void setUp() {
        networkCollector = new NetworkCollector();
    }

    @Test
    void collectorId_returnsNetworkId() {
        assertThat(networkCollector.collectorId()).isEqualTo("network");
    }

    @Test
    void getDescriptors_returnsNetworkMetricDescriptors() {
        List<MetricDescriptor> descriptors = networkCollector.getDescriptors();

        assertThat(descriptors).hasSize(6);
        assertThat(descriptors).extracting(MetricDescriptor::getName)
            .containsExactly(
                "network.bytes_sent",
                "network.bytes_recv",
                "network.packets_sent",
                "network.packets_recv",
                "network.errors",
                "network.drops");

        for (MetricDescriptor descriptor : descriptors) {
            assertThat(descriptor.getMetricType()).isEqualTo(MetricType.METRIC_TYPE_COUNTER);
            assertThat(descriptor.getValueType()).isEqualTo(ValueType.VALUE_TYPE_INT64);
        }
    }

    @Test
    void getDescriptor_returnsFirstDescriptorByDefault() {
        assertThat(networkCollector.getDescriptor()).isEqualTo(networkCollector.getDescriptors().get(0));
    }

    @Test
    void getInterval_defaultsToOneSecond() {
        assertThat(networkCollector.getInterval()).isEqualTo(Duration.ofSeconds(1));
    }

    @Test
    void getInterval_returnsConfiguredIntervalAfterInitialize() {
        networkCollector.initialize(new NetworkCollector.NetworkConfig(Set.of(), 42));

        assertThat(networkCollector.getInterval()).isEqualTo(Duration.ofSeconds(42));
    }

    @Test
    void getValidator_returnsThis() {
        // NetworkCollector implements CollectorConfigValidator, so it overrides the
        // interface default and returns itself.
        assertThat(networkCollector.getValidator()).isSameAs(networkCollector);
        assertThat(networkCollector.getValidator().supports(networkCollector)).isTrue();
    }

    @Test
    void supports_returnsTrueOnlyForNetworkCollector() {
        assertThat(networkCollector.supports(networkCollector)).isTrue();
        assertThat(networkCollector.supports(null)).isFalse();

        Collector other = mock(Collector.class);
        assertThat(networkCollector.supports(other)).isFalse();
    }

    @Test
    void validateConfig_returnsNoErrorsForMissingOptionalEntries() {
        MonitorDescriptor descriptor = monitorDescriptorWithEntries();

        assertThat(networkCollector.validateConfig(descriptor)).isEmpty();
    }

    @Test
    void validateConfig_acceptsValidConfiguredEntries() {
        MonitorDescriptor descriptor = monitorDescriptorWithEntries(
            stringEntry("collector.network.hidden_interfaces", "eth0,lo"),
            intEntry("collector.network.interval_seconds", 30));

        assertThat(networkCollector.validateConfig(descriptor)).isEmpty();
    }

    @Test
    void validateConfig_rejectsNonPositiveIntervalSeconds() {
        MonitorDescriptor descriptor = monitorDescriptorWithEntries(
            intEntry("collector.network.interval_seconds", 0));

        assertThat(networkCollector.validateConfig(descriptor)).isNotEmpty();

        descriptor = monitorDescriptorWithEntries(
            intEntry("collector.network.interval_seconds", -5));

        assertThat(networkCollector.validateConfig(descriptor)).isNotEmpty();
    }

    @Test
    void validateConfig_rejectsWrongTypeForNumericEntries() {
        MonitorDescriptor descriptor = monitorDescriptorWithEntries(
            stringEntry("collector.network.interval_seconds", "30"));

        assertThat(networkCollector.validateConfig(descriptor)).isNotEmpty();
    }

    @Test
    void parseConfig_parsesConfiguredEntries() {
        MonitorDescriptor descriptor = monitorDescriptorWithEntries(
            stringEntry("collector.network.hidden_interfaces", " eth0 , lo ,, eth1 "),
            intEntry("collector.network.interval_seconds", 30));

        CollectorConfig config = networkCollector.parseConfig(descriptor);

        assertThat(config).isInstanceOf(NetworkCollector.NetworkConfig.class);
        NetworkCollector.NetworkConfig networkConfig = (NetworkCollector.NetworkConfig) config;
        assertThat(networkConfig.hiddenInterfaces()).containsExactlyInAnyOrder("eth0", "lo", "eth1");
        assertThat(networkConfig.interval()).isEqualTo(Duration.ofSeconds(30));
    }

    @Test
    void parseConfig_rejectsWrongTypeForNumericEntries() {
        MonitorDescriptor descriptor = monitorDescriptorWithEntries(
            stringEntry("collector.network.interval_seconds", "30"));

        assertThatThrownBy(() -> networkCollector.parseConfig(descriptor))
            .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void parseConfig_appliesDefaultsForMissingEntries() {
        CollectorConfig config = networkCollector.parseConfig(monitorDescriptorWithEntries());

        assertThat(config).isInstanceOf(NetworkCollector.NetworkConfig.class);
        NetworkCollector.NetworkConfig networkConfig = (NetworkCollector.NetworkConfig) config;
        assertThat(networkConfig.hiddenInterfaces()).isEmpty();
        assertThat(networkConfig.interval()).isEqualTo(Duration.ofSeconds(10));
    }

    @Test
    void parseConfig_blankStringList_yieldsEmptySet() {
        MonitorDescriptor descriptor = monitorDescriptorWithEntries(
            stringEntry("collector.network.hidden_interfaces", " , , "));

        CollectorConfig config = networkCollector.parseConfig(descriptor);

        NetworkCollector.NetworkConfig networkConfig = (NetworkCollector.NetworkConfig) config;
        assertThat(networkConfig.hiddenInterfaces()).isEmpty();
    }

    @Test
    void networkConfig_recordAccessors() {
        NetworkCollector.NetworkConfig config = new NetworkCollector.NetworkConfig(Set.of("eth0"), 7);

        assertThat(config).isInstanceOf(CollectorConfig.class);
        assertThat(config.hiddenInterfaces()).containsExactly("eth0");
        assertThat(config.interval()).isEqualTo(Duration.ofSeconds(7));
    }

    @Test
    void collect_withoutConfig_returnsSixObservationsPerInterface() {
        List<NetworkIF> interfaces = realInterfaces();
        assertThat(interfaces).isNotEmpty();

        List<Observation> observations = networkCollector.collect();

        assertThat(observedPairs(observations))
            .containsExactlyInAnyOrderElementsOf(expectedPairs(interfaces));
        assertThat(observations).hasSize(interfaces.size() * 6);

        for (NetworkIF iface : interfaces) {
            List<Observation> ifaceObservations = observations.stream()
                .filter(observation -> interfaceFromContext(contextOf(observation)).equals(iface.getName()))
                .toList();

            assertThat(ifaceObservations).hasSize(6);
            assertThat(ifaceObservations).extracting(Observation::getMetric)
                .containsExactlyInAnyOrder(
                    "network.bytes_sent",
                    "network.bytes_recv",
                    "network.packets_sent",
                    "network.packets_recv",
                    "network.errors",
                    "network.drops");

            for (Observation observation : ifaceObservations) {
                assertThat(observation.getTimestamp()).isNotNull();
                Map<String, String> context = contextOf(observation);
                assertThat(context).containsEntry("interface", iface.getName());
            }
        }
    }

    @Test
    void collect_withHiddenInterfaces_skipsHiddenInterfaces() {
        List<NetworkIF> interfaces = realInterfaces();
        Set<String> hidden = Set.of(interfaces.get(0).getName());
        networkCollector.initialize(new NetworkCollector.NetworkConfig(hidden, 10));

        List<Observation> observations = networkCollector.collect();

        List<NetworkIF> visible = interfaces.stream()
            .filter(iface -> !hidden.contains(iface.getName()))
            .toList();
        assertThat(observedPairs(observations)).containsExactlyInAnyOrderElementsOf(expectedPairs(visible));
        assertThat(observations).hasSize(visible.size() * 6);
    }

    @Test
    void collect_withAllInterfacesHidden_returnsNoObservations() {
        List<NetworkIF> interfaces = realInterfaces();
        Set<String> hidden = interfaces.stream()
            .map(NetworkIF::getName)
            .collect(Collectors.toSet());
        networkCollector.initialize(new NetworkCollector.NetworkConfig(hidden, 10));

        assertThat(networkCollector.collect()).isEmpty();
    }

    private static ConfigurationEntry stringEntry(String key, String value) {
        return ConfigurationEntry.newBuilder()
            .setKey(key)
            .setValue(ConfigurationValue.newBuilder().setStringValue(value).build())
            .build();
    }

    private static ConfigurationEntry intEntry(String key, long value) {
        return ConfigurationEntry.newBuilder()
            .setKey(key)
            .setValue(ConfigurationValue.newBuilder().setIntValue(value).build())
            .build();
    }

    private static MonitorDescriptor monitorDescriptorWithEntries(ConfigurationEntry... entries) {
        MonitorDescriptor.Builder builder = MonitorDescriptor.newBuilder()
            .setId("network-monitor")
            .setName("Network Monitor");
        for (ConfigurationEntry entry : entries) {
            builder.addEntries(entry);
        }
        return builder.build();
    }

    private static List<NetworkIF> realInterfaces() {
        if (interfaces == null) {
            interfaces = List.copyOf(new SystemInfo().getHardware().getNetworkIFs());
        }
        return interfaces;
    }

    private static List<NetworkIF> interfaces;

    private static Map<String, String> contextOf(Observation observation) {
        return observation.getContext().getEntriesList().stream()
            .collect(Collectors.toMap(KeyValue::getKey, KeyValue::getValue));
    }

    private static String interfaceFromContext(Map<String, String> context) {
        return context.getOrDefault("interface", "");
    }

    private static Set<String> observedPairs(List<Observation> observations) {
        return observations.stream()
            .map(observation -> interfaceFromContext(contextOf(observation)))
            .collect(Collectors.toSet());
    }

    private static Set<String> expectedPairs(List<NetworkIF> interfaces) {
        return interfaces.stream()
            .map(NetworkIF::getName)
            .collect(Collectors.toSet());
    }
}
