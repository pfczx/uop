package com.platform.uop.unit.monitor.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.argThat;
import static org.mockito.Mockito.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.platform.uop.monitor.dto.RetentionPolicyResponse;
import com.platform.uop.monitor.entity.Monitor;
import com.platform.uop.monitor.service.RetentionService;
import com.platform.uop.monitor.entity.RetentionPolicy;
import com.platform.uop.monitor.repository.MonitorRepository;
import com.platform.uop.monitor.repository.RetentionPolicyRepository;
import com.platform.uop.observation.repository.ObservationRepository;

@ExtendWith(MockitoExtension.class)
class RetentionServiceTest {

  @Mock
  private RetentionPolicyRepository retentionPolicyRepository;

  @Mock
  private ObservationRepository observationRepository;

  @Mock
  private MonitorRepository monitorRepository;

  @Mock
  private PlatformTransactionManager transactionManager;

  @InjectMocks
  private RetentionService retentionService;

  private static final UUID MONITOR_ID = UUID.randomUUID();

  @Test
  void setRetentionPolicy_createsPolicyAndReturnsResponse() {
    when(retentionPolicyRepository.findByMonitorId(MONITOR_ID))
        .thenReturn(java.util.Optional.empty());
    when(retentionPolicyRepository.save(any(RetentionPolicy.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));

    RetentionPolicyResponse response = retentionService.setRetentionPolicy(MONITOR_ID, 7);

    assertThat(response.monitorId()).isEqualTo(MONITOR_ID);
    assertThat(response.retentionDays()).isEqualTo(7);
    verify(retentionPolicyRepository).save(any(RetentionPolicy.class));
  }

  @Test
  void setRetentionPolicy_updatesExistingPolicy() {
    RetentionPolicy existing = new RetentionPolicy(MONITOR_ID, 30);
    when(retentionPolicyRepository.findByMonitorId(MONITOR_ID))
        .thenReturn(java.util.Optional.of(existing));
    when(retentionPolicyRepository.save(any(RetentionPolicy.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));

    RetentionPolicyResponse response = retentionService.setRetentionPolicy(MONITOR_ID, 14);

    assertThat(existing.getRetentionDays()).isEqualTo(14);
    assertThat(response.retentionDays()).isEqualTo(14);
    verify(retentionPolicyRepository).save(existing);
  }

  @Test
  void setRetentionPolicy_rejectsLessThanOneDay() {
    assertThatThrownBy(() -> retentionService.setRetentionPolicy(MONITOR_ID, 0))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("retentionDays");
    assertThatThrownBy(() -> retentionService.setRetentionPolicy(MONITOR_ID, -5))
        .isInstanceOf(IllegalArgumentException.class);

    verify(retentionPolicyRepository, never()).findByMonitorId(any());
    verify(retentionPolicyRepository, never()).save(any());
  }

  @Test
  void getRetentionPolicy_returnsConfiguredPolicy() {
    Instant updatedAt = Instant.now();
    RetentionPolicy policy = new RetentionPolicy(MONITOR_ID, 60);
    policy.setUpdatedAt(updatedAt);
    when(retentionPolicyRepository.findByMonitorId(MONITOR_ID))
        .thenReturn(java.util.Optional.of(policy));

    RetentionPolicyResponse response = retentionService.getRetentionPolicy(MONITOR_ID);

    assertThat(response.monitorId()).isEqualTo(MONITOR_ID);
    assertThat(response.retentionDays()).isEqualTo(60);
    assertThat(response.updatedAt()).isEqualTo(updatedAt);
  }

  @Test
  void getRetentionPolicy_defaultsTo30DaysWhenNoneConfigured() {
    when(retentionPolicyRepository.findByMonitorId(MONITOR_ID))
        .thenReturn(java.util.Optional.empty());

    RetentionPolicyResponse response = retentionService.getRetentionPolicy(MONITOR_ID);

    assertThat(response.monitorId()).isEqualTo(MONITOR_ID);
    assertThat(response.retentionDays()).isEqualTo(30);
    assertThat(response.updatedAt()).isNull();
  }

  @Test
  void runRetentionCleanup_deletesObservationsOlderThanDefaultRetentionPeriod() {
    Instant now = Instant.now();
    Monitor monitor = new Monitor();
    monitor.setId(MONITOR_ID);
    when(monitorRepository.findAll()).thenReturn(List.of(monitor));
    when(retentionPolicyRepository.findAll()).thenReturn(List.of());

    retentionService.runRetentionCleanup();

    Instant expectedCutoff = now.minus(30, ChronoUnit.DAYS);
    verify(observationRepository)
        .deleteAllByMonitor_IdAndObservedAtBefore(
            eq(MONITOR_ID),
            closeTo(expectedCutoff));
  }

  @Test
  void runRetentionCleanup_usesPerMonitorRetentionDays() {
    Instant now = Instant.now();
    UUID otherId = UUID.randomUUID();

    Monitor monitor = new Monitor();
    monitor.setId(MONITOR_ID);
    Monitor other = new Monitor();
    other.setId(otherId);
    when(monitorRepository.findAll()).thenReturn(List.of(monitor, other));

    RetentionPolicy shortPolicy = new RetentionPolicy(MONITOR_ID, 7);
    when(retentionPolicyRepository.findAll()).thenReturn(List.of(shortPolicy));

    retentionService.runRetentionCleanup();

    // Monitor with a 7-day policy.
    verify(observationRepository)
        .deleteAllByMonitor_IdAndObservedAtBefore(
            eq(MONITOR_ID), closeTo(now.minus(7, ChronoUnit.DAYS)));
    // Monitor without a policy falls back to the default 30 days.
    verify(observationRepository)
        .deleteAllByMonitor_IdAndObservedAtBefore(
            eq(otherId), closeTo(now.minus(30, ChronoUnit.DAYS)));
  }

  private static Instant closeTo(Instant expected) {
    return argThat(actual -> actual != null
        && !actual.isBefore(expected.minusSeconds(2))
        && !actual.isAfter(expected.plusSeconds(2)));
  }
}
