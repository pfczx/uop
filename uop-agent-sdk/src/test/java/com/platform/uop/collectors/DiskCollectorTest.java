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
import oshi.software.os.OSFileStore;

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

class DiskCollectorTest {

    private DiskCollector diskCollector;

    @BeforeEach
    void setUp() {
        diskCollector = new DiskCollector();
    }

    @Test
    void collectorId_returnsDiskId() {
        assertThat(diskCollector.collectorId()).isEqualTo("disk");
    }

    @Test
    void getDescriptors_returnsDiskMetricDescriptors() {
        List<MetricDescriptor> descriptors = diskCollector.getDescriptors();

        assertThat(descriptors).hasSize(3);
        assertThat(descriptors).extracting(MetricDescriptor::getName)
            .containsExactly("disk.usage_percent", "disk.free_bytes", "disk.total_bytes");
    }

    @Test
    void getDescriptor_returnsFirstDescriptorByDefault() {
        assertThat(diskCollector.getDescriptor()).isEqualTo(diskCollector.getDescriptors().get(0));
    }

    @Test
    void getInterval_defaultsToOneSecond() {
        assertThat(diskCollector.getInterval()).isEqualTo(Duration.ofSeconds(1));
    }

    @Test
    void getInterval_returnsConfiguredIntervalAfterInitialize() {
        diskCollector.initialize(new DiskCollector.DiskConfig(Set.of(), Set.of(), 5.0, Duration.ofSeconds(42)));

        assertThat(diskCollector.getInterval()).isEqualTo(Duration.ofSeconds(42));
    }

    @Test
    void getValidator_returnsThis() {
        // DiskCollector implements CollectorConfigValidator, so it overrides the
        // interface default and returns itself.
        assertThat(diskCollector.getValidator()).isSameAs(diskCollector);
        assertThat(diskCollector.getValidator().supports(diskCollector)).isTrue();
    }

    @Test
    void supports_returnsTrueOnlyForDiskCollector() {
        assertThat(diskCollector.supports(diskCollector)).isTrue();
        assertThat(diskCollector.supports(null)).isFalse();

        Collector other = mock(Collector.class);
        assertThat(diskCollector.supports(other)).isFalse();
    }

    @Test
    void validateConfig_returnsNoErrorsForMissingOptionalEntries() {
        MonitorDescriptor descriptor = monitorDescriptorWithEntries();

        assertThat(diskCollector.validateConfig(descriptor)).isEmpty();
    }

    @Test
    void validateConfig_acceptsValidConfiguredEntries() {
        MonitorDescriptor descriptor = monitorDescriptorWithEntries(
            doubleEntry("collector.disk.min_free_percent", 12.5),
            intEntry("collector.disk.interval_seconds", 30));

        assertThat(diskCollector.validateConfig(descriptor)).isEmpty();
    }

    @Test
    void validateConfig_rejectsMinFreePercentOutOfRange() {
        MonitorDescriptor descriptor = monitorDescriptorWithEntries(
            doubleEntry("collector.disk.min_free_percent", 150.0));

        assertThat(diskCollector.validateConfig(descriptor)).isNotEmpty();
    }

    @Test
    void validateConfig_rejectsNonPositiveIntervalSeconds() {
        MonitorDescriptor descriptor = monitorDescriptorWithEntries(
            intEntry("collector.disk.interval_seconds", 0));

        assertThat(diskCollector.validateConfig(descriptor)).isNotEmpty();
    }

    @Test
    void validateConfig_rejectsWrongTypeForNumericEntries() {
        MonitorDescriptor descriptor = monitorDescriptorWithEntries(
            stringEntry("collector.disk.min_free_percent", "high"),
            stringEntry("collector.disk.interval_seconds", "30"));

        assertThat(diskCollector.validateConfig(descriptor)).isNotEmpty();
    }

    @Test
    void parseConfig_parsesConfiguredEntries() {
        MonitorDescriptor descriptor = monitorDescriptorWithEntries(
            stringEntry("collector.disk.hidden_mounts", " /mnt/a , /mnt/b ,, /mnt/c "),
            stringEntry("collector.disk.hidden_devices", "/dev/sda1,/dev/sda2"),
            doubleEntry("collector.disk.min_free_percent", 12.5),
            intEntry("collector.disk.interval_seconds", 30));

        CollectorConfig config = diskCollector.parseConfig(descriptor);

        assertThat(config).isInstanceOf(DiskCollector.DiskConfig.class);
        DiskCollector.DiskConfig diskConfig = (DiskCollector.DiskConfig) config;
        assertThat(diskConfig.hiddenMounts()).containsExactlyInAnyOrder("/mnt/a", "/mnt/b", "/mnt/c");
        assertThat(diskConfig.hiddenDevices()).containsExactlyInAnyOrder("/dev/sda1", "/dev/sda2");
        assertThat(diskConfig.minFreePercent()).isEqualTo(12.5);
        assertThat(diskConfig.interval()).isEqualTo(Duration.ofSeconds(30));
    }

    @Test
    void parseConfig_rejectsWrongTypeForNumericEntries() {
        MonitorDescriptor descriptor = monitorDescriptorWithEntries(
            stringEntry("collector.disk.min_free_percent", "high"),
            stringEntry("collector.disk.interval_seconds", "30"));

        assertThatThrownBy(() -> diskCollector.parseConfig(descriptor))
            .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void parseConfig_rejectsIntValueOutsideIntRange() {
        ConfigurationEntry entry = ConfigurationEntry.newBuilder()
            .setKey("collector.disk.interval_seconds")
            .setValue(ConfigurationValue.newBuilder().setIntValue(5_000_000_000L).build())
            .build();
        MonitorDescriptor descriptor = monitorDescriptorWithEntries(entry);

        assertThatThrownBy(() -> diskCollector.parseConfig(descriptor))
            .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void parseConfig_appliesDefaultsForMissingEntries() {
        CollectorConfig config = diskCollector.parseConfig(monitorDescriptorWithEntries());

        assertThat(config).isInstanceOf(DiskCollector.DiskConfig.class);
        DiskCollector.DiskConfig diskConfig = (DiskCollector.DiskConfig) config;
        assertThat(diskConfig.hiddenMounts()).isEmpty();
        assertThat(diskConfig.hiddenDevices()).isEmpty();
        assertThat(diskConfig.minFreePercent()).isEqualTo(5.0);
        assertThat(diskConfig.interval()).isEqualTo(Duration.ofSeconds(10));
    }

    @Test
    void parseConfig_blankStringList_yieldsEmptySet() {
        MonitorDescriptor descriptor = monitorDescriptorWithEntries(
            stringEntry("collector.disk.hidden_mounts", " , , "));

        CollectorConfig config = diskCollector.parseConfig(descriptor);

        DiskCollector.DiskConfig diskConfig = (DiskCollector.DiskConfig) config;
        assertThat(diskConfig.hiddenMounts()).isEmpty();
    }

    @Test
    void diskConfig_recordAccessors() {
        DiskCollector.DiskConfig config = new DiskCollector.DiskConfig(Set.of("/mnt/a"), Set.of("/dev/b"), 1.5, Duration.ofSeconds(3));

        assertThat(config).isInstanceOf(CollectorConfig.class);
        assertThat(config.hiddenMounts()).containsExactly("/mnt/a");
        assertThat(config.hiddenDevices()).containsExactly("/dev/b");
        assertThat(config.minFreePercent()).isEqualTo(1.5);
        assertThat(config.interval()).isEqualTo(Duration.ofSeconds(3));
    }

    @Test
    void collect_withoutConfig_returnsThreeObservationsPerFileStore() {
        List<OSFileStore> stores = realFileStores();
        assertThat(stores).isNotEmpty();

        List<Observation> observations = diskCollector.collect();

        assertThat(observedTriples(observations))
            .containsExactlyInAnyOrderElementsOf(expectedTriples(stores));
        assertThat(observations).hasSize(stores.size() * 3);

        for (OSFileStore store : stores) {
            List<Observation> storeObservations = observations.stream()
                .filter(observation -> tripleFromContext(contextOf(observation)).equals(tripleFromStore(store)))
                .toList();

            assertThat(storeObservations).hasSize(3);
            assertThat(storeObservations).extracting(Observation::getMetric)
                .containsExactly("disk.usage_percent", "disk.free_bytes", "disk.total_bytes");

            for (Observation observation : storeObservations) {
                assertThat(observation.getTimestamp()).isNotNull();
                Map<String, String> context = contextOf(observation);
                assertThat(context).containsEntry("mount", store.getMount())
                    .containsEntry("device", store.getName())
                    .containsEntry("fstype", store.getType());
            }

            // The three observations of one store must be self-consistent.
            Observation usage = storeObservations.get(0);
            Observation freeObservation = storeObservations.get(1);
            Observation totalObservation = storeObservations.get(2);

            long total = totalObservation.getValue().getIntValue();
            long free = freeObservation.getValue().getIntValue();
            double expectedUsage = total > 0 ? (double) (total - free) / total * 100.0 : 0.0;
            double actualUsage = usage.getValue().getDoubleValue();
            double tolerance = Math.max(1e-6, Math.abs(expectedUsage) * 1e-6);
            assertThat(Math.abs(actualUsage - expectedUsage)).isLessThan(tolerance);
        }
    }

    @Test
    void collect_withHiddenMounts_skipsHiddenStores() {
        List<OSFileStore> stores = realFileStores();
        Set<String> hiddenMounts = Set.of(stores.get(0).getMount());
        diskCollector.initialize(new DiskCollector.DiskConfig(hiddenMounts, Set.of(), 5.0, Duration.ofSeconds(10)));

        List<Observation> observations = diskCollector.collect();

        List<OSFileStore> visible = stores.stream().filter(store -> !hiddenMounts.contains(store.getMount())).toList();
        assertThat(observedTriples(observations)).containsExactlyInAnyOrderElementsOf(expectedTriples(visible));
        assertThat(observations).hasSize(visible.size() * 3);
    }

    @Test
    void collect_withHiddenDevices_skipsHiddenStores() {
        List<OSFileStore> stores = realFileStores();
        Set<String> hiddenDevices = Set.of(stores.get(0).getName());
        diskCollector.initialize(new DiskCollector.DiskConfig(Set.of(), hiddenDevices, 5.0, Duration.ofSeconds(10)));

        List<Observation> observations = diskCollector.collect();

        List<OSFileStore> visible = stores.stream().filter(store -> !hiddenDevices.contains(store.getName())).toList();
        assertThat(observedTriples(observations)).containsExactlyInAnyOrderElementsOf(expectedTriples(visible));
        assertThat(observations).hasSize(visible.size() * 3);
    }

    @Test
    void collect_withHiddenMountsAndDevices_skipsSelectedStores() {
        List<OSFileStore> stores = realFileStores();
        Set<String> hiddenMounts = Set.of(stores.get(0).getMount());
        Set<String> hiddenDevices = Set.of(stores.get(1).getName());
        diskCollector.initialize(new DiskCollector.DiskConfig(hiddenMounts, hiddenDevices, 5.0, Duration.ofSeconds(10)));

        List<Observation> observations = diskCollector.collect();

        List<OSFileStore> visible = stores.stream()
            .filter(store -> !hiddenMounts.contains(store.getMount()))
            .filter(store -> !hiddenDevices.contains(store.getName()))
            .toList();
        assertThat(observedTriples(observations)).containsExactlyInAnyOrderElementsOf(expectedTriples(visible));
        assertThat(observations).hasSize(visible.size() * 3);
    }

    @Test
    void collect_withAllStoresHidden_returnsNoObservations() {
        List<OSFileStore> stores = realFileStores();
        Set<String> hiddenMounts = stores.stream().map(store -> store.getMount()).collect(Collectors.toSet());
        diskCollector.initialize(new DiskCollector.DiskConfig(hiddenMounts, Set.of(), 5.0, Duration.ofSeconds(10)));

        assertThat(diskCollector.collect()).isEmpty();
    }

    @Test
    void collect_ignoresMinFreePercent() {
        List<OSFileStore> stores = realFileStores();
        diskCollector.initialize(new DiskCollector.DiskConfig(Set.of(), Set.of(), 0.0, Duration.ofSeconds(10)));

        assertThat(diskCollector.collect()).hasSize(stores.size() * 3);
    }

    private static ConfigurationEntry stringEntry(String key, String value) {
        return ConfigurationEntry.newBuilder()
            .setKey(key)
            .setValue(ConfigurationValue.newBuilder().setStringValue(value).build())
            .build();
    }

    private static ConfigurationEntry doubleEntry(String key, double value) {
        return ConfigurationEntry.newBuilder()
            .setKey(key)
            .setValue(ConfigurationValue.newBuilder().setDoubleValue(value).build())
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
            .setId("disk-monitor")
            .setName("Disk Monitor");
        for (ConfigurationEntry entry : entries) {
            builder.addEntries(entry);
        }
        return builder.build();
    }

    private static List<OSFileStore> realFileStores() {
        if (fileStores == null) {
            fileStores = new SystemInfo().getOperatingSystem().getFileSystem().getFileStores();
        }
        return fileStores;
    }

    private static List<OSFileStore> fileStores;

    private static Map<String, String> contextOf(Observation observation) {
        return observation.getContext().getEntriesList().stream()
            .collect(Collectors.toMap(KeyValue::getKey, KeyValue::getValue));
    }

    private static String tripleFromContext(Map<String, String> context) {
        return context.getOrDefault("mount", "")
            + "|"
            + context.getOrDefault("device", "")
            + "|"
            + context.getOrDefault("fstype", "");
    }

    private static String tripleFromStore(OSFileStore store) {
        return store.getMount() + "|" + store.getName() + "|" + store.getType();
    }

    private static Set<String> observedTriples(List<Observation> observations) {
        return observations.stream()
            .map(observation -> tripleFromContext(contextOf(observation)))
            .collect(Collectors.toSet());
    }

    private static Set<String> expectedTriples(List<OSFileStore> stores) {
        return stores.stream()
            .map(DiskCollectorTest::tripleFromStore)
            .collect(Collectors.toSet());
    }
}
