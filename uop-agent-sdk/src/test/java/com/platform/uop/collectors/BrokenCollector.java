package com.platform.uop.collectors;

import com.platform.uop.agent.sdk.Collector;
import com.platform.uop.agent.sdk.CollectorConfig;
import com.platform.uop.proto.v1.MetricDescriptor;
import com.platform.uop.proto.v1.Observation;

import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Test collector without a no-arg constructor; AgentLauncher must skip it
 * when instantiating discovered collectors.
 */
@Component
public class BrokenCollector implements Collector {

    public BrokenCollector(String requiredArgument) {
        // no no-arg constructor on purpose
    }

    @Override
    public String collectorId() {
        return "broken";
    }

    @Override
    public List<MetricDescriptor> getDescriptors() {
        return List.of();
    }

    @Override
    public void initialize(CollectorConfig config) {
        // no initialization
    }

    @Override
    public List<Observation> collect() {
        return List.of();
    }
}
