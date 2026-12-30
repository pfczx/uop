package com.platform.uop.monitor.service;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;

import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.stereotype.Service;

import com.platform.uop.monitor.dto.RetentionPolicyResponse;
import com.platform.uop.monitor.entity.Monitor;
import com.platform.uop.monitor.entity.RetentionPolicy;
import com.platform.uop.monitor.repository.MonitorRepository;
import com.platform.uop.monitor.repository.RetentionPolicyRepository;
import com.platform.uop.observation.repository.ObservationRepository;

import lombok.RequiredArgsConstructor;

@Service
public class RetentionService {

  private static final int DEFAULT_RETENTION_DAYS = 30;

  private final RetentionPolicyRepository retentionPolicyRepository;
  private final ObservationRepository observationRepository;
  private final MonitorRepository monitorRepository;
  private final PlatformTransactionManager transactionManager;
  private final TransactionTemplate transactionTemplate;

  private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor();

  public RetentionService(
      RetentionPolicyRepository retentionPolicyRepository,
      ObservationRepository observationRepository,
      MonitorRepository monitorRepository,
      PlatformTransactionManager transactionManager) {
    this.retentionPolicyRepository = retentionPolicyRepository;
    this.observationRepository = observationRepository;
    this.monitorRepository = monitorRepository;
    this.transactionManager = transactionManager;
    this.transactionTemplate = new TransactionTemplate(transactionManager);
  }

  @PostConstruct
  public void init() {
    long initialDelay = initialDelayUntil2am();
    scheduler.scheduleAtFixedRate(this::runRetentionCleanup, initialDelay, 24, TimeUnit.HOURS);
  }

  @PreDestroy
  public void shutdown() {
    scheduler.shutdown();
    try {
      if (!scheduler.awaitTermination(10, TimeUnit.SECONDS)) {
        scheduler.shutdownNow();
      }
    } catch (InterruptedException e) {
      scheduler.shutdownNow();
      Thread.currentThread().interrupt();
    }
  }

  private long initialDelayUntil2am() {
    ZonedDateTime now = ZonedDateTime.now();
    ZonedDateTime target = now.toLocalDate().atTime(2, 0).atZone(ZoneId.systemDefault());
    if (!target.isAfter(now)) {
      target = target.plusDays(1);
    }
    return Duration.between(now, target).getSeconds();
  }

  public RetentionPolicyResponse setRetentionPolicy(UUID monitorId, int retentionDays) {
    return transactionTemplate.execute(status -> {
      if (retentionDays < 1) {
        throw new IllegalArgumentException("retentionDays must be at least 1");
      }
      RetentionPolicy policy = retentionPolicyRepository.findByMonitorId(monitorId)
          .orElseGet(() -> new RetentionPolicy(monitorId, retentionDays));
      policy.setRetentionDays(retentionDays);
      policy = retentionPolicyRepository.save(policy);
      return toResponse(policy);
    });
  }

  public RetentionPolicyResponse getRetentionPolicy(UUID monitorId) {
    return retentionPolicyRepository.findByMonitorId(monitorId)
        .map(this::toResponse)
        .orElse(new RetentionPolicyResponse(monitorId, DEFAULT_RETENTION_DAYS, null));
  }

  public void runRetentionCleanup() {
    transactionTemplate.execute(status -> {
      Instant now = Instant.now();
      Map<UUID, Integer> policies = retentionPolicyRepository.findAll().stream()
          .collect(Collectors.toMap(RetentionPolicy::getMonitorId, RetentionPolicy::getRetentionDays));

      for (Monitor monitor : monitorRepository.findAll()) {
        Integer retentionDays = policies.getOrDefault(monitor.getId(), DEFAULT_RETENTION_DAYS);
        Instant cutoff = now.minus(retentionDays, ChronoUnit.DAYS);
        observationRepository.deleteAllByMonitor_IdAndObservedAtBefore(monitor.getId(), cutoff);
      }
      return null;
    });
  }

  private RetentionPolicyResponse toResponse(RetentionPolicy policy) {
    return new RetentionPolicyResponse(
        policy.getMonitorId(),
        policy.getRetentionDays(),
        policy.getUpdatedAt());
  }
}
