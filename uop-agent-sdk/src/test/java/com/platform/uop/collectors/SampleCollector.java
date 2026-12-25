package com.platform.uop.collectors;

import com.platform.uop.agent.sdk.Collector;
import com.platform.uop.agent.sdk.CollectorConfig;
import com.platform.uop.proto.v1.MetricDescriptor;
import com.platform.uop.proto.v1.Observation;

import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Simple test collector that is discovered by AgentLauncher classpath scanning.
 */
@Component
public class SampleCollector implements Collector {

    @Override
    public String collectorId() {
        return "sample";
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
