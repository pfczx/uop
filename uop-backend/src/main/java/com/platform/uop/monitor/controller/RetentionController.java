package com.platform.uop.monitor.controller;

import com.platform.uop.monitor.dto.RetentionPolicyRequest;
import com.platform.uop.monitor.dto.RetentionPolicyResponse;
import com.platform.uop.monitor.service.RetentionService;
import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/workspaces/{workspaceId}/monitors/{monitorId}/retention")
@RequiredArgsConstructor
public class RetentionController {

  private final RetentionService retentionService;

  @GetMapping
  @PreAuthorize("@workspaceSecurity.canManageMembers(#workspaceId, authentication)")
  public RetentionPolicyResponse getRetentionPolicy(
      @PathVariable UUID workspaceId,
      @PathVariable UUID monitorId) {
    return retentionService.getRetentionPolicy(monitorId);
  }

  @PutMapping
  @PreAuthorize("@workspaceSecurity.canManageMembers(#workspaceId, authentication)")
  public RetentionPolicyResponse setRetentionPolicy(
      @PathVariable UUID workspaceId,
      @PathVariable UUID monitorId,
      @Valid @RequestBody RetentionPolicyRequest request) {
    return retentionService.setRetentionPolicy(monitorId, request.retentionDays());
  }
}
