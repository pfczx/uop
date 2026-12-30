package com.platform.uop.monitor.service;

import com.platform.uop.monitor.entity.Monitor;
import com.platform.uop.monitor.repository.AgentCredentialRepository;
import com.platform.uop.monitor.repository.MonitorRepository;
import com.platform.uop.monitor.repository.RetentionPolicyRepository;
import com.platform.uop.observation.repository.ObservationBatchRepository;
import com.platform.uop.observation.repository.ObservationRepository;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Deletes a monitor together with everything that references it
 * (observations, batch receipts, agent credentials, retention policy).
 * Used by monitor deletion and by workspace deletion so foreign keys never
 * block a delete; the workspace cascade reuses the same logic.
 */
@Service
@RequiredArgsConstructor
public class MonitorCleanupService {

  private final MonitorRepository monitorRepository;
  private final ObservationRepository observationRepository;
  private final ObservationBatchRepository batchRepository;
  private final AgentCredentialRepository credentialRepository;
  private final RetentionPolicyRepository retentionPolicyRepository;

  @Transactional
  public void removeCascade(UUID monitorId) {
    observationRepository.deleteAllByMonitor_Id(monitorId);
    batchRepository.deleteAllByMonitor_Id(monitorId);
    credentialRepository.deleteAllByMonitor_Id(monitorId);
    retentionPolicyRepository.deleteByMonitorId(monitorId);
    monitorRepository.deleteById(monitorId);
  }

  @Transactional
  public void removeCascade(Monitor monitor) {
    removeCascade(monitor.getId());
  }
}
