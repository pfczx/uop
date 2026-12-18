package com.platform.uop.agent.sdk;

import com.platform.uop.proto.v1.MonitorDescriptor;

import java.util.List;

public interface CollectorConfigValidator {

    List<String> validateConfig(MonitorDescriptor descriptor);

    CollectorConfig parseConfig(MonitorDescriptor descriptor);

    boolean supports(Collector collector);
}