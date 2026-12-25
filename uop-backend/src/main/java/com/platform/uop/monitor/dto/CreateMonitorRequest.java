package com.platform.uop.monitor.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.NotBlank;
import java.util.List;
import java.util.UUID;

public record CreateMonitorRequest(
    @NotBlank String name,
    @NotNull List<@NotNull @NotBlank String> enabledCollectors
) {
}