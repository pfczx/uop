package com.platform.uop.workspace.controller;

import com.platform.uop.auth.security.UserPrincipal;
import com.platform.uop.workspace.dto.AddWorkspaceMemberRequest;
import com.platform.uop.workspace.dto.CreateWorkspaceRequest;
import com.platform.uop.workspace.dto.UpdateWorkspaceMemberRequest;
import com.platform.uop.workspace.dto.UpdateWorkspaceRequest;
import com.platform.uop.workspace.dto.WorkspaceMemberResponse;
import com.platform.uop.workspace.dto.WorkspaceResponse;
import com.platform.uop.workspace.service.WorkspaceService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;

@RestController
@RequestMapping("/api/workspaces")
@RequiredArgsConstructor
public class WorkspaceController {

  private final WorkspaceService workspaceService;

  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  public WorkspaceResponse create(
      @Valid @RequestBody CreateWorkspaceRequest request,
      @AuthenticationPrincipal UserPrincipal principal) {
    if (principal == null || principal.getUser() == null) {
      throw new ResponseStatusException(
          HttpStatus.UNAUTHORIZED, "Authentication required");
    }
    return workspaceService.create(request, principal.getUser().getId());
  }

  @GetMapping
  @PreAuthorize("hasRole('ADMIN')")
  public List<WorkspaceResponse> findAll() {
    return workspaceService.findAll();
  }

  @GetMapping("/my")
  public List<WorkspaceResponse> findMyWorkspaces(
      @AuthenticationPrincipal UserPrincipal principal) {
    if (principal == null || principal.getUser() == null) {
      throw new ResponseStatusException(
          HttpStatus.UNAUTHORIZED, "Authentication required");
    }
    return workspaceService.findMyWorkspaces(principal.getUser().getId());
  }

  @GetMapping("/{id}")
  @PreAuthorize("hasRole('ADMIN')")
  public WorkspaceResponse findById(@PathVariable UUID id) {
    return workspaceService.findById(id);
  }

  @PutMapping("/{id}")
  @PreAuthorize("hasRole('ADMIN') or @workspaceSecurity.isOwner(#id, principal)")
  public WorkspaceResponse update(
      @PathVariable UUID id,
      @Valid @RequestBody UpdateWorkspaceRequest request) {
    return workspaceService.update(id, request);
  }

  @DeleteMapping("/{id}")
  @PreAuthorize("hasRole('ADMIN') or @workspaceSecurity.isOwner(#id, principal)")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void delete(@PathVariable UUID id) {
    workspaceService.delete(id);
  }

  @GetMapping("/{id}/members")
  @PreAuthorize("hasRole('ADMIN') or @workspaceSecurity.canManageMembers(#id, principal)")
  public List<WorkspaceMemberResponse> findWorkspaceMembers(
      @PathVariable UUID id) {
    return workspaceService.findWorkspaceMembers(id);
  }

  @PostMapping("/{id}/members")
  @PreAuthorize("hasRole('ADMIN') or @workspaceSecurity.canManageMembers(#id, principal)")
  @ResponseStatus(HttpStatus.CREATED)
  public WorkspaceMemberResponse addMember(
      @PathVariable UUID id,
      @Valid @RequestBody AddWorkspaceMemberRequest request) {
    return workspaceService.addMember(request, id);
  }

  @PatchMapping("/{id}/members/role")
  @PreAuthorize("hasRole('ADMIN') or @workspaceSecurity.canManageMembers(#id, principal)")
  public WorkspaceMemberResponse updateMemberRole(
      @PathVariable UUID id,
      @Valid @RequestBody UpdateWorkspaceMemberRequest request) {
    return workspaceService.updateMemberRole(request, id);
  }

  @DeleteMapping("/{id}/members/{email}")
  @PreAuthorize("hasRole('ADMIN') or @workspaceSecurity.canManageMembers(#id, principal)")
  public void removeMember(
      @PathVariable UUID id,
      @PathVariable String email) {
    workspaceService.removeMember(id, email);
  }

}
