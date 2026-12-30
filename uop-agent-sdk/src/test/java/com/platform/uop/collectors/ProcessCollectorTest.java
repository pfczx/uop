package com.platform.uop.collectors;

import com.platform.uop.agent.sdk.Collector;
import com.platform.uop.agent.sdk.CollectorConfig;
import com.platform.uop.proto.v1.ConfigurationEntry;
import com.platform.uop.proto.v1.ConfigurationValue;
import com.platform.uop.proto.v1.MetricDescriptor;
import com.platform.uop.proto.v1.MonitorDescriptor;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

class ProcessCollectorTest {

    private ProcessCollector processCollector;

    @BeforeEach
    void setUp() {
        processCollector = new ProcessCollector();
    }

    @Test
    void collectorId_returnsProcessId() {
        assertThat(processCollector.collectorId()).isEqualTo("process");
    }

    @Test
    void getDescriptors_returnsProcessMetricDescriptors() {
        List<MetricDescriptor> descriptors = processCollector.getDescriptors();

        assertThat(descriptors).hasSize(6);
        assertThat(descriptors).extracting(MetricDescriptor::getName)
            .containsExactly("process.cpu_percent", "process.memory_percent", "process.rss_bytes",
                "process.threads", "process.fds", "process.uptime");
    }

    @Test
    void getDescriptor_returnsFirstDescriptorByDefault() {
        assertThat(processCollector.getDescriptor()).isEqualTo(processCollector.getDescriptors().get(0));
    }

    @Test
    void getInterval_defaultsToOneSecond() {
        assertThat(processCollector.getInterval()).isEqualTo(Duration.ofSeconds(1));
    }

    @Test
    void getInterval_returnsConfiguredIntervalAfterInitialize() {
        processCollector.initialize(new ProcessCollector.ProcessConfig("java", Set.of(), 20, 30));

        assertThat(processCollector.getInterval()).isEqualTo(Duration.ofSeconds(30));
    }

    @Test
    void getValidator_returnsThis() {
        // ProcessCollector implements CollectorConfigValidator, so it overrides the
        // interface default and returns itself.
        assertThat(processCollector.getValidator()).isSameAs(processCollector);
        assertThat(processCollector.getValidator().supports(processCollector)).isTrue();
    }

    @Test
    void supports_returnsTrueOnlyForProcessCollector() {
        assertThat(processCollector.supports(processCollector)).isTrue();
        assertThat(processCollector.supports(null)).isFalse();

        Collector other = mock(Collector.class);
        assertThat(processCollector.supports(other)).isFalse();
    }

    @Test
    void validateConfig_acceptsWhenNameContainsIsSet() {
        MonitorDescriptor descriptor = monitorDescriptorWithEntries(
            stringEntry("collector.process.name_contains", "java"),
            intEntry("collector.process.interval_seconds", 10));

        assertThat(processCollector.validateConfig(descriptor)).isEmpty();
    }

    @Test
    void validateConfig_acceptsWhenPidListIsSet() {
        MonitorDescriptor descriptor = monitorDescriptorWithEntries(
            stringEntry("collector.process.pid_list", "1,2,3"),
            intEntry("collector.process.interval_seconds", 10));

        assertThat(processCollector.validateConfig(descriptor)).isEmpty();
    }

    @Test
    void validateConfig_rejectsWhenNeitherNameContainsNorPidListIsSet() {
        MonitorDescriptor descriptor = monitorDescriptorWithEntries(
            intEntry("collector.process.max_processes", 50),
            intEntry("collector.process.interval_seconds", 10));

        assertThat(processCollector.validateConfig(descriptor))
            .contains("ProcessCollector requires name_contains or pid_list");
    }

    @Test
    void validateConfig_rejectsNonPositiveIntervalSeconds() {
        MonitorDescriptor descriptor = monitorDescriptorWithEntries(
            stringEntry("collector.process.name_contains", "java"),
            intEntry("collector.process.interval_seconds", 0));

        assertThat(processCollector.validateConfig(descriptor)).isNotEmpty();
    }

    @Test
    void parseConfig_parsesAllConfiguredFields() {
        MonitorDescriptor descriptor = monitorDescriptorWithEntries(
            stringEntry("collector.process.name_contains", "java"),
            stringEntry("collector.process.pid_list", "123, 456 , 789"),
            intEntry("collector.process.max_processes", 20),
            intEntry("collector.process.interval_seconds", 30));

        CollectorConfig config = processCollector.parseConfig(descriptor);

        assertThat(config).isInstanceOf(ProcessCollector.ProcessConfig.class);
        ProcessCollector.ProcessConfig processConfig = (ProcessCollector.ProcessConfig) config;
        assertThat(processConfig.nameContains()).isEqualTo("java");
        assertThat(processConfig.pidList()).containsExactlyInAnyOrder("123", "456", "789");
        assertThat(processConfig.maxProcesses()).isEqualTo(20);
        assertThat(processConfig.interval()).isEqualTo(Duration.ofSeconds(30));
    }

    @Test
    void parseConfig_appliesDefaultsForMissingEntries() {
        CollectorConfig config = processCollector.parseConfig(monitorDescriptorWithEntries());

        assertThat(config).isInstanceOf(ProcessCollector.ProcessConfig.class);
        ProcessCollector.ProcessConfig processConfig = (ProcessCollector.ProcessConfig) config;
        assertThat(processConfig.nameContains()).isEmpty();
        assertThat(processConfig.pidList()).isEmpty();
        assertThat(processConfig.maxProcesses()).isEqualTo(50);
        assertThat(processConfig.interval()).isEqualTo(Duration.ofSeconds(10));
    }

    @Test
    void parseConfig_rejectsWrongTypeForNumericEntries() {
        MonitorDescriptor descriptor = monitorDescriptorWithEntries(
            stringEntry("collector.process.interval_seconds", "thirty"));

        assertThatThrownBy(() -> processCollector.parseConfig(descriptor))
            .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void processConfig_recordAccessors() {
        ProcessCollector.ProcessConfig config = new ProcessCollector.ProcessConfig(
            "java", Set.of("1", "2"), 25, Duration.ofSeconds(7).getSeconds() > 0 ? 7 : 7);

        assertThat(config).isInstanceOf(CollectorConfig.class);
        assertThat(config.nameContains()).isEqualTo("java");
        assertThat(config.pidList()).containsExactlyInAnyOrder("1", "2");
        assertThat(config.maxProcesses()).isEqualTo(25);
        assertThat(config.interval()).isEqualTo(Duration.ofSeconds(7));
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
            .setId("process-monitor")
            .setName("Process Monitor");
        for (ConfigurationEntry entry : entries) {
            builder.addEntries(entry);
        }
        return builder.build();
    }
}
