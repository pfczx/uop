package com.platform.uop.monitor.dto;

import jakarta.validation.constraints.Min;

public record RetentionPolicyRequest(
    @Min(1) Integer retentionDays
) {
}
