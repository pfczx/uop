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

class DiskIoCollectorTest {

    private DiskIoCollector diskIoCollector;

    @BeforeEach
    void setUp() {
        diskIoCollector = new DiskIoCollector();
    }

    @Test
    void collectorId_returnsDiskioId() {
        assertThat(diskIoCollector.collectorId()).isEqualTo("diskio");
    }

    @Test
    void getDescriptors_returnsDiskioMetricDescriptors() {
        List<MetricDescriptor> descriptors = diskIoCollector.getDescriptors();

        assertThat(descriptors).hasSize(6);
        assertThat(descriptors).extracting(MetricDescriptor::getName)
            .containsExactly(
                "diskio.read_bytes",
                "diskio.write_bytes",
                "diskio.read_ops",
                "diskio.write_ops",
                "diskio.read_time_ms",
                "diskio.write_time_ms");
    }

    @Test
    void getDescriptor_returnsFirstDescriptorByDefault() {
        assertThat(diskIoCollector.getDescriptor()).isEqualTo(diskIoCollector.getDescriptors().get(0));
    }

    @Test
    void getInterval_defaultsToOneSecond() {
        assertThat(diskIoCollector.getInterval()).isEqualTo(Duration.ofSeconds(1));
    }

    @Test
    void getInterval_returnsConfiguredIntervalAfterInitialize() {
        diskIoCollector.initialize(new DiskIoCollector.DiskIoConfig(Set.of(), 42));

        assertThat(diskIoCollector.getInterval()).isEqualTo(Duration.ofSeconds(42));
    }

    @Test
    void getValidator_returnsThis() {
        // DiskIoCollector implements CollectorConfigValidator, so it overrides the
        // interface default and returns itself.
        assertThat(diskIoCollector.getValidator()).isSameAs(diskIoCollector);
        assertThat(diskIoCollector.getValidator().supports(diskIoCollector)).isTrue();
    }

    @Test
    void supports_returnsTrueOnlyForDiskIoCollector() {
        assertThat(diskIoCollector.supports(diskIoCollector)).isTrue();
        assertThat(diskIoCollector.supports(null)).isFalse();

        Collector other = mock(Collector.class);
        assertThat(diskIoCollector.supports(other)).isFalse();
    }

    @Test
    void validateConfig_returnsNoErrorsForMissingOptionalEntries() {
        MonitorDescriptor descriptor = monitorDescriptorWithEntries();

        assertThat(diskIoCollector.validateConfig(descriptor)).isEmpty();
    }

    @Test
    void validateConfig_acceptsValidConfiguredEntries() {
        MonitorDescriptor descriptor = monitorDescriptorWithEntries(
            stringEntry("collector.diskio.hidden_devices", "/dev/sda1"),
            intEntry("collector.diskio.interval_seconds", 30));

        assertThat(diskIoCollector.validateConfig(descriptor)).isEmpty();
    }

    @Test
    void validateConfig_rejectsNonPositiveIntervalSeconds() {
        MonitorDescriptor descriptor = monitorDescriptorWithEntries(
            intEntry("collector.diskio.interval_seconds", 0));

        assertThat(diskIoCollector.validateConfig(descriptor)).isNotEmpty();

        descriptor = monitorDescriptorWithEntries(
            intEntry("collector.diskio.interval_seconds", -5));

        assertThat(diskIoCollector.validateConfig(descriptor)).isNotEmpty();
    }

    @Test
    void validateConfig_rejectsWrongTypeForNumericEntries() {
        MonitorDescriptor descriptor = monitorDescriptorWithEntries(
            stringEntry("collector.diskio.interval_seconds", "30"));

        assertThat(diskIoCollector.validateConfig(descriptor)).isNotEmpty();
    }

    @Test
    void parseConfig_parsesConfiguredEntries() {
        MonitorDescriptor descriptor = monitorDescriptorWithEntries(
            stringEntry("collector.diskio.hidden_devices", " /dev/sda1 , /dev/sda2 ,, /dev/sda3 "),
            intEntry("collector.diskio.interval_seconds", 30));

        CollectorConfig config = diskIoCollector.parseConfig(descriptor);

        assertThat(config).isInstanceOf(DiskIoCollector.DiskIoConfig.class);
        DiskIoCollector.DiskIoConfig diskIoConfig = (DiskIoCollector.DiskIoConfig) config;
        assertThat(diskIoConfig.hiddenDevices()).containsExactlyInAnyOrder("/dev/sda1", "/dev/sda2", "/dev/sda3");
        assertThat(diskIoConfig.interval()).isEqualTo(Duration.ofSeconds(30));
    }

    @Test
    void parseConfig_rejectsWrongTypeForNumericEntries() {
        MonitorDescriptor descriptor = monitorDescriptorWithEntries(
            stringEntry("collector.diskio.interval_seconds", "30"));

        assertThatThrownBy(() -> diskIoCollector.parseConfig(descriptor))
            .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void parseConfig_appliesDefaultsForMissingEntries() {
        CollectorConfig config = diskIoCollector.parseConfig(monitorDescriptorWithEntries());

        assertThat(config).isInstanceOf(DiskIoCollector.DiskIoConfig.class);
        DiskIoCollector.DiskIoConfig diskIoConfig = (DiskIoCollector.DiskIoConfig) config;
        assertThat(diskIoConfig.hiddenDevices()).isEmpty();
        assertThat(diskIoConfig.interval()).isEqualTo(Duration.ofSeconds(10));
    }

    @Test
    void parseConfig_blankStringList_yieldsEmptySet() {
        MonitorDescriptor descriptor = monitorDescriptorWithEntries(
            stringEntry("collector.diskio.hidden_devices", " , , "));

        CollectorConfig config = diskIoCollector.parseConfig(descriptor);

        DiskIoCollector.DiskIoConfig diskIoConfig = (DiskIoCollector.DiskIoConfig) config;
        assertThat(diskIoConfig.hiddenDevices()).isEmpty();
    }

    @Test
    void diskIoConfig_recordAccessors() {
        DiskIoCollector.DiskIoConfig config = new DiskIoCollector.DiskIoConfig(Set.of("/dev/sda"), 7);

        assertThat(config).isInstanceOf(CollectorConfig.class);
        assertThat(config.hiddenDevices()).containsExactly("/dev/sda");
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
            .setId("diskio-monitor")
            .setName("Disk I/O Monitor");
        for (ConfigurationEntry entry : entries) {
            builder.addEntries(entry);
        }
        return builder.build();
    }
}
