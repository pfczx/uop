package com.platform.uop.monitor.dto;

import java.util.UUID;

public record MonitorDescriptorStatus(
    UUID monitorId,
    String version,
    boolean applied,
    String error
) {
}