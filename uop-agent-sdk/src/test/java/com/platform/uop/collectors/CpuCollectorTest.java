package com.platform.uop.collectors;

import com.platform.uop.agent.sdk.Collector;
import com.platform.uop.agent.sdk.CollectorConfig;
import com.platform.uop.proto.v1.ConfigurationEntry;
import com.platform.uop.proto.v1.ConfigurationValue;
import com.platform.uop.proto.v1.MetricDescriptor;
import com.platform.uop.proto.v1.MonitorDescriptor;
import com.platform.uop.proto.v1.Observation;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

class CpuCollectorTest {

    private CpuCollector cpuCollector;

    @BeforeEach
    void setUp() {
        cpuCollector = new CpuCollector();
    }

    @Test
    void collectorId_returnsCpuId() {
        assertThat(cpuCollector.collectorId()).isEqualTo("cpu");
    }

    @Test
    void getDescriptors_returnsCpuMetricDescriptors() {
        List<MetricDescriptor> descriptors = cpuCollector.getDescriptors();

        assertThat(descriptors).hasSize(5);
        assertThat(descriptors).extracting(MetricDescriptor::getName)
            .containsExactly(
                "cpu.usage_percent",
                "cpu.cores",
                "cpu.load_1m",
                "cpu.load_5m",
                "cpu.load_15m");
    }

    @Test
    void getInterval_defaultsToOneSecond() {
        assertThat(cpuCollector.getInterval()).isEqualTo(Duration.ofSeconds(1));
    }

    @Test
    void getInterval_returnsConfiguredIntervalAfterInitialize() {
        cpuCollector.initialize(new CpuCollector.CpuConfig(42));

        assertThat(cpuCollector.getInterval()).isEqualTo(Duration.ofSeconds(42));
    }

    @Test
    void getValidator_returnsThis() {
        // CpuCollector implements CollectorConfigValidator, so it overrides the
        // interface default and returns itself.
        assertThat(cpuCollector.getValidator()).isSameAs(cpuCollector);
        assertThat(cpuCollector.getValidator().supports(cpuCollector)).isTrue();
    }

    @Test
    void supports_returnsTrueOnlyForCpuCollector() {
        assertThat(cpuCollector.supports(cpuCollector)).isTrue();
        assertThat(cpuCollector.supports(null)).isFalse();

        Collector other = mock(Collector.class);
        assertThat(cpuCollector.supports(other)).isFalse();
    }

    @Test
    void validateConfig_returnsNoErrorsForMissingOptionalEntries() {
        MonitorDescriptor descriptor = monitorDescriptorWithEntries();

        assertThat(cpuCollector.validateConfig(descriptor)).isEmpty();
    }

    @Test
    void validateConfig_acceptsValidConfiguredEntries() {
        MonitorDescriptor descriptor = monitorDescriptorWithEntries(
            intEntry("collector.cpu.interval_seconds", 30));

        assertThat(cpuCollector.validateConfig(descriptor)).isEmpty();
    }

    @Test
    void validateConfig_rejectsNonPositiveIntervalSeconds() {
        MonitorDescriptor descriptor = monitorDescriptorWithEntries(
            intEntry("collector.cpu.interval_seconds", 0));

        assertThat(cpuCollector.validateConfig(descriptor)).isNotEmpty();
    }

    @Test
    void validateConfig_rejectsNegativeIntervalSeconds() {
        MonitorDescriptor descriptor = monitorDescriptorWithEntries(
            intEntry("collector.cpu.interval_seconds", -5));

        assertThat(cpuCollector.validateConfig(descriptor)).isNotEmpty();
    }

    @Test
    void validateConfig_rejectsWrongTypeForIntervalSeconds() {
        MonitorDescriptor descriptor = monitorDescriptorWithEntries(
            stringEntry("collector.cpu.interval_seconds", "30"));

        assertThat(cpuCollector.validateConfig(descriptor)).isNotEmpty();
    }

    @Test
    void parseConfig_parsesConfiguredEntries() {
        MonitorDescriptor descriptor = monitorDescriptorWithEntries(
            intEntry("collector.cpu.interval_seconds", 30));

        CollectorConfig config = cpuCollector.parseConfig(descriptor);

        assertThat(config).isInstanceOf(CpuCollector.CpuConfig.class);
        CpuCollector.CpuConfig cpuConfig = (CpuCollector.CpuConfig) config;
        assertThat(cpuConfig.intervalSeconds()).isEqualTo(30);
        assertThat(cpuConfig.interval()).isEqualTo(Duration.ofSeconds(30));
    }

    @Test
    void parseConfig_appliesDefaultsForMissingEntries() {
        CollectorConfig config = cpuCollector.parseConfig(monitorDescriptorWithEntries());

        assertThat(config).isInstanceOf(CpuCollector.CpuConfig.class);
        CpuCollector.CpuConfig cpuConfig = (CpuCollector.CpuConfig) config;
        assertThat(cpuConfig.intervalSeconds()).isEqualTo(10);
        assertThat(cpuConfig.interval()).isEqualTo(Duration.ofSeconds(10));
    }

    @Test
    void parseConfig_rejectsWrongTypeForIntervalSeconds() {
        MonitorDescriptor descriptor = monitorDescriptorWithEntries(
            stringEntry("collector.cpu.interval_seconds", "30"));

        assertThatThrownBy(() -> cpuCollector.parseConfig(descriptor))
            .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void cpuConfig_recordAccessors() {
        CpuCollector.CpuConfig config = new CpuCollector.CpuConfig(7);

        assertThat(config).isInstanceOf(CollectorConfig.class);
        assertThat(config.intervalSeconds()).isEqualTo(7);
        assertThat(config.interval()).isEqualTo(Duration.ofSeconds(7));
    }

    @Test
    void collect_returnsCpuObservations() {
        List<Observation> observations = cpuCollector.collect();

        assertThat(observations).isNotEmpty();
        assertThat(observations).extracting(Observation::getMetric)
            .contains("cpu.usage_percent", "cpu.cores", "cpu.load_1m", "cpu.load_5m", "cpu.load_15m");

        // cpu.usage_percent should report overall usage under context core="all"
        assertThat(observations).filteredOn(observation -> "cpu.usage_percent".equals(observation.getMetric()))
            .anyMatch(observation -> observation.getContext().getEntriesList().stream()
                .anyMatch(entry -> "core".equals(entry.getKey()) && "all".equals(entry.getValue())));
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
            .setId("cpu-monitor")
            .setName("Cpu Monitor");
        for (ConfigurationEntry entry : entries) {
            builder.addEntries(entry);
        }
        return builder.build();
    }
}
