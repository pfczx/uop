package com.platform.uop.collectors;

import com.platform.uop.agent.sdk.Collector;
import com.platform.uop.agent.sdk.CollectorConfig;
import com.platform.uop.proto.v1.ConfigurationEntry;
import com.platform.uop.proto.v1.ConfigurationValue;
import com.platform.uop.proto.v1.KeyValue;
import com.platform.uop.proto.v1.MetricDescriptor;
import com.platform.uop.proto.v1.MonitorDescriptor;
import com.platform.uop.proto.v1.Observation;
import oshi.SystemInfo;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

class MemoryCollectorTest {

    private MemoryCollector memoryCollector;

    @BeforeEach
    void setUp() {
        memoryCollector = new MemoryCollector();
    }

    @Test
    void collectorId_returnsMemoryId() {
        assertThat(memoryCollector.collectorId()).isEqualTo("memory");
    }

    @Test
    void getDescriptors_returnsMemoryMetricDescriptors() {
        List<MetricDescriptor> descriptors = memoryCollector.getDescriptors();

        assertThat(descriptors).hasSize(7);
        assertThat(descriptors).extracting(MetricDescriptor::getName)
            .containsExactly(
                "memory.usage_percent",
                "memory.used_bytes",
                "memory.free_bytes",
                "memory.total_bytes",
                "memory.swap_used_bytes",
                "memory.swap_free_bytes",
                "memory.swap_total_bytes");
    }

    @Test
    void getDescriptor_returnsFirstDescriptorByDefault() {
        assertThat(memoryCollector.getDescriptor()).isEqualTo(memoryCollector.getDescriptors().get(0));
    }

    @Test
    void getInterval_defaultsToOneSecond() {
        assertThat(memoryCollector.getInterval()).isEqualTo(Duration.ofSeconds(1));
    }

    @Test
    void getInterval_returnsConfiguredIntervalAfterInitialize() {
        memoryCollector.initialize(new MemoryCollector.MemoryConfig(42));

        assertThat(memoryCollector.getInterval()).isEqualTo(Duration.ofSeconds(42));
    }

    @Test
    void getValidator_returnsThis() {
        // MemoryCollector implements CollectorConfigValidator, so it overrides the
        // interface default and returns itself.
        assertThat(memoryCollector.getValidator()).isSameAs(memoryCollector);
        assertThat(memoryCollector.getValidator().supports(memoryCollector)).isTrue();
    }

    @Test
    void supports_returnsTrueOnlyForMemoryCollector() {
        assertThat(memoryCollector.supports(memoryCollector)).isTrue();
        assertThat(memoryCollector.supports(null)).isFalse();

        Collector other = mock(Collector.class);
        assertThat(memoryCollector.supports(other)).isFalse();
    }

    @Test
    void validateConfig_returnsNoErrorsForMissingOptionalEntries() {
        MonitorDescriptor descriptor = monitorDescriptorWithEntries();

        assertThat(memoryCollector.validateConfig(descriptor)).isEmpty();
    }

    @Test
    void validateConfig_acceptsValidConfiguredEntries() {
        MonitorDescriptor descriptor = monitorDescriptorWithEntries(
            intEntry("collector.memory.interval_seconds", 30));

        assertThat(memoryCollector.validateConfig(descriptor)).isEmpty();
    }

    @Test
    void validateConfig_rejectsNonPositiveIntervalSeconds() {
        MonitorDescriptor descriptor = monitorDescriptorWithEntries(
            intEntry("collector.memory.interval_seconds", 0));

        assertThat(memoryCollector.validateConfig(descriptor)).isNotEmpty();
    }

    @Test
    void validateConfig_rejectsNegativeIntervalSeconds() {
        MonitorDescriptor descriptor = monitorDescriptorWithEntries(
            intEntry("collector.memory.interval_seconds", -5));

        assertThat(memoryCollector.validateConfig(descriptor)).isNotEmpty();
    }

    @Test
    void validateConfig_rejectsWrongTypeForNumericEntries() {
        MonitorDescriptor descriptor = monitorDescriptorWithEntries(
            stringEntry("collector.memory.interval_seconds", "30"));

        assertThat(memoryCollector.validateConfig(descriptor)).isNotEmpty();
    }

    @Test
    void parseConfig_parsesConfiguredEntries() {
        MonitorDescriptor descriptor = monitorDescriptorWithEntries(
            intEntry("collector.memory.interval_seconds", 30));

        CollectorConfig config = memoryCollector.parseConfig(descriptor);

        assertThat(config).isInstanceOf(MemoryCollector.MemoryConfig.class);
        MemoryCollector.MemoryConfig memoryConfig = (MemoryCollector.MemoryConfig) config;
        assertThat(memoryConfig.interval()).isEqualTo(Duration.ofSeconds(30));
    }

    @Test
    void parseConfig_rejectsWrongTypeForNumericEntries() {
        MonitorDescriptor descriptor = monitorDescriptorWithEntries(
            stringEntry("collector.memory.interval_seconds", "30"));

        assertThatThrownBy(() -> memoryCollector.parseConfig(descriptor))
            .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void parseConfig_appliesDefaultForMissingEntries() {
        CollectorConfig config = memoryCollector.parseConfig(monitorDescriptorWithEntries());

        assertThat(config).isInstanceOf(MemoryCollector.MemoryConfig.class);
        MemoryCollector.MemoryConfig memoryConfig = (MemoryCollector.MemoryConfig) config;
        assertThat(memoryConfig.interval()).isEqualTo(Duration.ofSeconds(10));
    }

    @Test
    void memoryConfig_recordAccessors() {
        MemoryCollector.MemoryConfig config = new MemoryCollector.MemoryConfig(7);

        assertThat(config).isInstanceOf(CollectorConfig.class);
        assertThat(config.interval()).isEqualTo(Duration.ofSeconds(7));
    }

    @Test
    void collect_returnsSevenObservationsWithEmptyContext() {
        List<Observation> observations = memoryCollector.collect();

        assertThat(observations).hasSize(7);
        assertThat(observations).extracting(Observation::getMetric)
            .containsExactlyInAnyOrder(
                "memory.usage_percent",
                "memory.used_bytes",
                "memory.free_bytes",
                "memory.total_bytes",
                "memory.swap_used_bytes",
                "memory.swap_free_bytes",
                "memory.swap_total_bytes");

        for (Observation observation : observations) {
            assertThat(observation.getTimestamp()).isNotNull();
            assertThat(observation.getContext().getEntriesList()).isEmpty();
        }

        // Self-consistency: used + free == total, usage percent matches
        Observation totalObservation = observationFor(observations, "memory.total_bytes");
        Observation usedObservation = observationFor(observations, "memory.used_bytes");
        Observation freeObservation = observationFor(observations, "memory.free_bytes");
        Observation usageObservation = observationFor(observations, "memory.usage_percent");

        long total = totalObservation.getValue().getIntValue();
        long used = usedObservation.getValue().getIntValue();
        long free = freeObservation.getValue().getIntValue();
        double expectedUsage = total > 0 ? (double) used / total * 100.0 : 0.0;
        double actualUsage = usageObservation.getValue().getDoubleValue();
        double tolerance = Math.max(1e-6, Math.abs(expectedUsage) * 1e-6);
        assertThat(used + free).isEqualTo(total);
        assertThat(Math.abs(actualUsage - expectedUsage)).isLessThan(tolerance);

        // Swap consistency: swapUsed + swapFree == swapTotal
        Observation swapTotalObservation = observationFor(observations, "memory.swap_total_bytes");
        Observation swapUsedObservation = observationFor(observations, "memory.swap_used_bytes");
        Observation swapFreeObservation = observationFor(observations, "memory.swap_free_bytes");

        long swapTotal = swapTotalObservation.getValue().getIntValue();
        long swapUsed = swapUsedObservation.getValue().getIntValue();
        long swapFree = swapFreeObservation.getValue().getIntValue();
        assertThat(swapUsed + swapFree).isEqualTo(swapTotal);
    }

    private static Observation observationFor(List<Observation> observations, String metric) {
        return observations.stream()
            .filter(o -> o.getMetric().equals(metric))
            .findFirst()
            .orElseThrow(() -> new AssertionError("Missing observation for metric '" + metric + "'"));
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
            .setId("memory-monitor")
            .setName("Memory Monitor");
        for (ConfigurationEntry entry : entries) {
            builder.addEntries(entry);
        }
        return builder.build();
    }

    private static Map<String, String> contextOf(Observation observation) {
        return observation.getContext().getEntriesList().stream()
            .collect(Collectors.toMap(KeyValue::getKey, KeyValue::getValue));
    }
}
