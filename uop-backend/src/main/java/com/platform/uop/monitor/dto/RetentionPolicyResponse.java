package com.platform.uop.monitor.dto;

import java.time.Instant;
import java.util.UUID;

public record RetentionPolicyResponse(
    UUID monitorId,
    Integer retentionDays,
    Instant updatedAt
) {
}
