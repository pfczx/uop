package com.platform.uop.monitor.dto;

import java.time.Instant;
import java.util.UUID;

import com.platform.uop.monitor.entity.Monitor;

public record MonitorResponse(
    UUID id,
    UUID workspaceId,
    String name,
    String description,
    boolean active,
    Instant createdAt,
    Instant updatedAt) {

  public static MonitorResponse from(Monitor monitor) {
    return new MonitorResponse(
        monitor.getId(),
        monitor.getWorkspace().getId(),
        monitor.getDescriptor().getName(),
        monitor.getDescriptor().getDescription(),
        monitor.getDescriptor().getActive(),
        monitor.getCreatedAt(),
        monitor.getUpdatedAt());
  }
}
