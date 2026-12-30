package com.platform.uop.monitor.repository;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import com.platform.uop.monitor.entity.RetentionPolicy;

public interface RetentionPolicyRepository extends JpaRepository<RetentionPolicy, UUID> {

  Optional<RetentionPolicy> findByMonitorId(UUID monitorId);

  boolean existsByMonitorId(UUID monitorId);

  void deleteByMonitorId(UUID monitorId);
}
