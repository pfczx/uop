package com.platform.uop.monitor.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.NotBlank;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public record CreateMonitorRequest(
    @NotBlank String name,
    @NotNull List<@NotNull @NotBlank String> enabledCollectors,
    Map<String, Map<String, String>> collectorConfig
) {
  public CreateMonitorRequest {
    collectorConfig = collectorConfig == null ? Map.of() : collectorConfig;
  }

  public CreateMonitorRequest(
      @NotBlank String name,
      @NotNull List<@NotNull @NotBlank String> enabledCollectors) {
    this(name, enabledCollectors, Map.of());
  }
}