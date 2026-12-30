package com.platform.uop.monitor.service;

import static org.springframework.http.HttpStatus.CONFLICT;
import static org.springframework.http.HttpStatus.NOT_FOUND;

import java.util.List;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.server.ResponseStatusException;

import com.platform.uop.monitor.dto.CreateMonitorRequest;
import com.platform.uop.monitor.dto.DescriptorPatchRequest;
import com.platform.uop.monitor.dto.MonitorDescriptorStatus;
import com.platform.uop.monitor.dto.MonitorResponse;
import com.platform.uop.monitor.dto.RemoveMonitorRequest;
import com.platform.uop.monitor.dto.SetActiveRequest;
import com.platform.uop.monitor.dto.SetInactiveRequest;
import com.platform.uop.monitor.dto.UpdateMonitorRequest;
import com.platform.uop.monitor.entity.Monitor;
import com.platform.uop.monitor.repository.MonitorRepository;
import com.platform.uop.proto.v1.MonitorDescriptor;
import com.platform.uop.workspace.entity.Workspace;
import com.platform.uop.workspace.repository.WorkspaceRepository;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
@Transactional
public class MonitorService {

  private final MonitorRepository monitorRepository;
  private final WorkspaceRepository workspaceRepository;
  private final AgentCredentialService agentCredentialService;
  private final AgentConnectionService agentConnectionService;
  private final MonitorCleanupService monitorCleanupService;
  private final DescriptorBuilder descriptorBuilder;

  @Value("${installer-url}")
  private String installerUrl;

  @Value("${platform-grpc-url}")
  private String platformGrpcUrl;

  @Value("${platform-url}")
  private String platformUrl;

  private Workspace getWorkspace(UUID workspaceId) {
    return workspaceRepository.findById(workspaceId)
        .orElseThrow(() -> new ResponseStatusException(
            NOT_FOUND, "Workspace not found"));
  }

  private Monitor getMonitor(UUID workspaceId, UUID monitorId) {
    return monitorRepository.findByIdAndWorkspaceId(monitorId, workspaceId)
        .orElseThrow(() -> new ResponseStatusException(
            NOT_FOUND, "Monitor not found"));
  }

  public MonitorResponse create(
      com.platform.uop.proto.v1.MonitorDescriptor descriptor,
      UUID workspaceId) {

    Workspace workspace = getWorkspace(workspaceId);

    Monitor monitor = new Monitor(workspace, descriptor);
    monitor = monitorRepository.save(monitor);

    return MonitorResponse.from(monitor);
  }

  public List<MonitorResponse> findByWorkspace(UUID workspaceId) {
    getWorkspace(workspaceId);
    return monitorRepository.findAllByWorkspaceId(workspaceId).stream()
        .map(MonitorResponse::from)
        .toList();
  }

  public MonitorResponse update(
      UpdateMonitorRequest request,
      UUID workspaceId,
      UUID monitorId) {

    getWorkspace(workspaceId);
    Monitor monitor = getMonitor(workspaceId, monitorId);

    MonitorDescriptor newDescriptor = request.descriptor();
    if (newDescriptor == null
        || newDescriptor.getId() == null
        || !newDescriptor.getId().equals(monitor.getDescriptor().getId())) {
      throw new ResponseStatusException(
          CONFLICT, "Monitor descriptor ID cannot be changed");
    }

    monitor.updateDescriptor(newDescriptor);
    monitorRepository.save(monitor);

    synchronizeDescriptorAfterCommit(monitor.getId(),
        monitor.getDescriptor());

    return MonitorResponse.from(monitor);
  }

  public MonitorDescriptor patchDescriptor(
      UUID workspaceId,
      UUID monitorId,
      DescriptorPatchRequest request) {

    getWorkspace(workspaceId);
    Monitor monitor = getMonitor(workspaceId, monitorId);

    MonitorDescriptor patched = descriptorBuilder.mergeEntries(
        monitor.getDescriptor(),
        request.entries() == null ? List.of() : request.entries(),
        request.removeKeys() == null ? List.of() : request.removeKeys());

    if (!patched.getId().equals(monitor.getDescriptor().getId())) {
      throw new ResponseStatusException(
          CONFLICT, "Monitor descriptor ID cannot be changed");
    }

    monitor.updateDescriptor(patched);
    monitorRepository.save(monitor);

    synchronizeDescriptorAfterCommit(monitor.getId(),
        monitor.getDescriptor());

    return monitor.getDescriptor();
  }

  public void remove(UUID workspaceId, UUID monitorId) {
    Monitor monitor = getMonitor(workspaceId, monitorId);

    // Cascade: delete observations, batch receipts and agent credentials
    // before the monitor itself — otherwise FK constraints reject the delete.
    monitorCleanupService.removeCascade(monitor);

    afterCommit(() -> agentConnectionService.closeMonitorConnection(monitorId));
  }

  public MonitorResponse setActive(UUID workspaceId, UUID monitorId) {
    Monitor monitor = getMonitor(workspaceId, monitorId);

    monitor.setActive();
    monitorRepository.save(monitor);

    synchronizeDescriptorAfterCommit(
        monitor.getId(), monitor.getDescriptor());

    return MonitorResponse.from(monitor);
  }

  public MonitorResponse setInactive(UUID workspaceId, UUID monitorId) {
    Monitor monitor = getMonitor(workspaceId, monitorId);

    monitor.setInactive();
    monitorRepository.save(monitor);

    synchronizeDescriptorAfterCommit(
        monitor.getId(), monitor.getDescriptor());

    return MonitorResponse.from(monitor);
  }

  public String generateInstallationCommand(
      UUID workspaceId,
      UUID monitorId) {

    Monitor monitor = getMonitor(workspaceId, monitorId);

    String registrationToken = agentCredentialService.createRegistrationToken(monitor.getId());

    String jarUrl = platformUrl
        + "/api/v1/workspaces/" + workspaceId
        + "/monitors/" + monitor.getId()
        + "/agent/jar?token=" + registrationToken;

    return "curl -fsSL '" + installerUrl
        + "' | sh -s -- --platform '" + platformGrpcUrl
        + "' --token '" + registrationToken
        + "' --jar-url '" + jarUrl + "'";
  }

  public MonitorDescriptor getDescriptor(UUID workspaceId, UUID monitorId) {
    Monitor monitor = getMonitor(workspaceId, monitorId);
    return monitor.getDescriptor();
  }

  public MonitorDescriptorStatus getDescriptorStatus(UUID workspaceId, UUID monitorId) {
    Monitor monitor = getMonitor(workspaceId, monitorId);

    return new MonitorDescriptorStatus(
        monitor.getId(),
        monitor.getDescriptor().getVersion(),
        monitor.getDescriptorError() == null,
        monitor.getDescriptorError()
    );
  }

  private void synchronizeDescriptorAfterCommit(
      UUID monitorId,
      MonitorDescriptor descriptor) {

    afterCommit(() -> agentConnectionService.sendDescriptor(monitorId, descriptor));
  }

  private void afterCommit(Runnable action) {
    if (!TransactionSynchronizationManager.isSynchronizationActive()) {
      action.run();
      return;
    }

    TransactionSynchronizationManager.registerSynchronization(
        new TransactionSynchronization() {
          @Override
          public void afterCommit() {
            action.run();
          }
        });
  }
}
