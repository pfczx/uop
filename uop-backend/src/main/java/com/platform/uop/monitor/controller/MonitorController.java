package com.platform.uop.monitor.controller;

import com.platform.uop.collector.CollectorRegistryService;
import com.platform.uop.collector.model.CollectorDefinition;
import com.platform.uop.monitor.dto.CreateMonitorRequest;
import com.platform.uop.monitor.dto.MonitorDescriptorStatus;
import com.platform.uop.monitor.dto.MonitorResponse;
import com.platform.uop.monitor.dto.UpdateMonitorRequest;
import com.platform.uop.monitor.service.DescriptorBuilder;
import com.platform.uop.monitor.service.MonitorService;
import com.platform.uop.proto.v1.MonitorDescriptor;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/workspaces/{workspaceId}/monitors")
@RequiredArgsConstructor
public class MonitorController {

  private final MonitorService monitorService;
  private final CollectorRegistryService registry;
  private final DescriptorBuilder descriptorBuilder;

  @GetMapping("/collectors/registry")
  public List<CollectorDefinition> getRegistry() {
    return registry.getAll();
  }

  @GetMapping
  @PreAuthorize("@workspaceSecurity.canManageMembers(#workspaceId, authentication)")
  public List<MonitorResponse> findByWorkspace(@PathVariable UUID workspaceId) {
    return monitorService.findByWorkspace(workspaceId);
  }

  @PostMapping
  @PreAuthorize("@workspaceSecurity.canManageMembers(#workspaceId, authentication)")
  public ResponseEntity<MonitorResponse> create(
      @PathVariable UUID workspaceId,
      @Valid @RequestBody CreateMonitorRequest request) {

    MonitorDescriptor descriptor = descriptorBuilder.buildDescriptor(
        request.name(), 
        UUID.randomUUID().toString(), 
        request.enabledCollectors());

    return ResponseEntity.status(HttpStatus.CREATED)
        .body(monitorService.create(descriptor, workspaceId));
  }

  @PutMapping("/{monitorId}")
  @PreAuthorize("@workspaceSecurity.canManageMembers(#workspaceId, authentication)")
  public ResponseEntity<MonitorResponse> update(
      @PathVariable UUID workspaceId,
      @PathVariable UUID monitorId,
      @Valid @RequestBody UpdateMonitorRequest request) {

    return ResponseEntity.ok(
        monitorService.update(request, workspaceId, monitorId));
  }

  @DeleteMapping("/{monitorId}")
  @PreAuthorize("@workspaceSecurity.canManageMembers(#workspaceId, authentication)")
  public ResponseEntity<Void> remove(
      @PathVariable UUID workspaceId,
      @PathVariable UUID monitorId) {

    monitorService.remove(workspaceId, monitorId);

    return ResponseEntity.noContent().build();
  }

  @PatchMapping("/{monitorId}/active")
  @PreAuthorize("@workspaceSecurity.canManageMembers(#workspaceId, authentication)")
  public ResponseEntity<MonitorResponse> setActive(
      @PathVariable UUID workspaceId,
      @PathVariable UUID monitorId) {

    return ResponseEntity.ok(
        monitorService.setActive(workspaceId, monitorId));
  }

  @PatchMapping("/{monitorId}/inactive")
  @PreAuthorize("@workspaceSecurity.canManageMembers(#workspaceId, authentication)")
  public ResponseEntity<MonitorResponse> setInactive(
      @PathVariable UUID workspaceId,
      @PathVariable UUID monitorId) {

    return ResponseEntity.ok(
        monitorService.setInactive(workspaceId, monitorId));
  }

  @PostMapping("/{monitorId}/installation-command")
  @PreAuthorize("@workspaceSecurity.canManageMembers(#workspaceId, authentication)")
  public ResponseEntity<String> generateInstallationCommand(
      @PathVariable UUID workspaceId,
      @PathVariable UUID monitorId) {

    return ResponseEntity.ok(
        monitorService.generateInstallationCommand(workspaceId, monitorId));
  }

  @GetMapping("/{monitorId}/descriptor")
  @PreAuthorize("@workspaceSecurity.canManageMembers(#workspaceId, authentication)")
  public MonitorDescriptor getDescriptor(
      @PathVariable UUID workspaceId,
      @PathVariable UUID monitorId) {
    return monitorService.getDescriptor(workspaceId, monitorId);
  }

  @GetMapping("/{monitorId}/status")
  @PreAuthorize("@workspaceSecurity.canManageMembers(#workspaceId, authentication)")
  public MonitorDescriptorStatus getStatus(
      @PathVariable UUID workspaceId,
      @PathVariable UUID monitorId) {
    return monitorService.getDescriptorStatus(workspaceId, monitorId);
  }
}