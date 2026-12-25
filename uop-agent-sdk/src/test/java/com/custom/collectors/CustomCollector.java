package com.custom.collectors;

import com.platform.uop.agent.sdk.Collector;
import com.platform.uop.agent.sdk.CollectorConfig;
import com.platform.uop.proto.v1.MetricDescriptor;
import com.platform.uop.proto.v1.Observation;

import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Test collector living in the custom collectors package.
 */
@Component
public class CustomCollector implements Collector {

    @Override
    public String collectorId() {
        return "custom";
    }

    @Override
    public List<MetricDescriptor> getDescriptors() {
        return List.of();
    }

    @Override
    public void initialize(CollectorConfig config) {
        // no configuration for this collector
    }

    @Override
    public List<Observation> collect() {
        return List.of();
    }
}
