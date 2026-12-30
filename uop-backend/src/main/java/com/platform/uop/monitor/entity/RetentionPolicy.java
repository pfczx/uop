package com.platform.uop.monitor.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.validation.constraints.Min;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@Entity
@Table(name = "retention_policies")
@NoArgsConstructor
public class RetentionPolicy {

  @Id
  @Column(name = "monitor_id", nullable = false)
  private UUID monitorId;

  @Column(name = "retention_days", nullable = false)
  @Min(1)
  private Integer retentionDays = 30;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt;

  @Column(name = "updated_at", nullable = false)
  private Instant updatedAt;

  public RetentionPolicy(UUID monitorId, Integer retentionDays) {
    this.monitorId = monitorId;
    this.retentionDays = retentionDays;
  }

  @PrePersist
  protected void onCreate() {
    Instant now = Instant.now();
    this.createdAt = now;
    this.updatedAt = now;
  }

  @PreUpdate
  protected void onUpdate() {
    this.updatedAt = Instant.now();
  }
}
