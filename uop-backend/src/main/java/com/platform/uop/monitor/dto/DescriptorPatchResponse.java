package com.platform.uop.monitor.dto;

import java.util.UUID;

public record DescriptorPatchResponse(
    UUID monitorId,
    String message,
    MonitorDescriptorView descriptorView
) {
}
