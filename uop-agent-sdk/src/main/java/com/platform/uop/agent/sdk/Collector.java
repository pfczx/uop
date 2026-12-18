package com.platform.uop.agent.sdk;

import com.platform.uop.proto.v1.MetricDescriptor;
import com.platform.uop.proto.v1.MonitorDescriptor;
import com.platform.uop.proto.v1.Observation;

import java.util.List;
import java.time.Duration;

public interface Collector {

    String collectorId();

    List<MetricDescriptor> getDescriptors();

    default MetricDescriptor getDescriptor() {
        List<MetricDescriptor> descriptors = getDescriptors();
        return descriptors.isEmpty() ? null : descriptors.get(0);
    }

    default CollectorConfigValidator getValidator() {
        return null;
    }

    void initialize(CollectorConfig config);

    List<Observation> collect();

    default Duration getInterval() {
        return Duration.ofSeconds(1);
    }
}