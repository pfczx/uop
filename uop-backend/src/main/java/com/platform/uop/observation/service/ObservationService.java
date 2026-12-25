package com.platform.uop.observation.service;

import static org.springframework.http.HttpStatus.BAD_REQUEST;
import static org.springframework.http.HttpStatus.NOT_FOUND;

import com.platform.uop.monitor.entity.Monitor;
import com.platform.uop.monitor.repository.MonitorRepository;
import com.platform.uop.observation.entity.ObservationBatch;
import com.platform.uop.observation.entity.ObservationEntity;
import com.platform.uop.observation.repository.ObservationBatchRepository;
import com.platform.uop.observation.repository.ObservationRepository;
import com.platform.uop.proto.v1.ConfigurationEntry;
import com.platform.uop.proto.v1.MetricDescriptor;
import com.platform.uop.proto.v1.MonitorDescriptor;
import com.platform.uop.proto.v1.Observation;
import com.platform.uop.proto.v1.Value;
import com.platform.uop.proto.v1.ValueType;

import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@RequiredArgsConstructor
@Transactional
public class ObservationService {

  private static final int MAX_BATCH_SIZE = 1_000;

  private final ObservationRepository observationRepository;
  private final ObservationBatchRepository batchReceiptRepository;
  private final MonitorRepository monitorRepository;

  // Cache per monitor descriptor for validation
  private final Map<String, DescriptorValidationCache> validationCache = new ConcurrentHashMap<>();

  public BatchSaveResult saveBatch(
      UUID monitorId,
      String batchId,
      List<Observation> observations) {

    validateBatch(batchId, observations);

    Monitor monitor = monitorRepository.findById(monitorId)
        .orElseThrow(() -> new ResponseStatusException(
            NOT_FOUND, "Monitor not found"));

    if (batchReceiptRepository.existsByMonitor_IdAndBatchId(
        monitorId, batchId)) {
      return new BatchSaveResult(true, 0);
    }

    // Get or build validation cache
    DescriptorValidationCache cache = getOrBuildCache(monitor.getDescriptor());

    // Validate each observation against descriptor
    for (Observation obs : observations) {
      validateObservation(obs, cache);
    }

    List<ObservationEntity> entities = observations.stream()
        .map(observation -> new ObservationEntity(monitor, observation))
        .toList();

    // Insert the batch receipt before the observations: the receipt
    // unique constraint (monitor_id, batch_id) is the serialization
    // point for concurrent duplicate batches.
    try {
      batchReceiptRepository.saveAndFlush(
          new ObservationBatch(monitor, batchId));
    } catch (DataIntegrityViolationException exception) {
      return new BatchSaveResult(true, 0);
    }

    observationRepository.saveAll(entities);

    return new BatchSaveResult(false, entities.size());
  }

  @Transactional(readOnly = true)
  public Page<ObservationEntity> findByMonitor(
      UUID monitorId,
      Pageable pageable) {

    if (!monitorRepository.existsById(monitorId)) {
      throw new ResponseStatusException(NOT_FOUND, "Monitor not found");
    }

    return observationRepository
        .findAllByMonitor_IdOrderByObservedAtDesc(monitorId, pageable);
  }

  @Transactional(readOnly = true)
  public List<ObservationEntity> findByMonitorAndTimeRange(
      UUID monitorId,
      Instant from,
      Instant to) {

    if (!monitorRepository.existsById(monitorId)) {
      throw new ResponseStatusException(NOT_FOUND, "Monitor not found");
    }

    if (from == null || to == null || from.isAfter(to)) {
      throw new ResponseStatusException(
          BAD_REQUEST, "Invalid observation time range");
    }

    return observationRepository
        .findAllByMonitor_IdAndObservedAtBetweenOrderByObservedAtAsc(
            monitorId, from, to);
  }

  private void validateBatch(
      String batchId,
      List<Observation> observations) {

    if (batchId == null || batchId.isBlank() || batchId.length() > 128) {
      throw new ResponseStatusException(
          BAD_REQUEST, "Invalid observation batch ID");
    }

    if (observations == null || observations.isEmpty()
        || observations.size() > MAX_BATCH_SIZE) {
      throw new ResponseStatusException(
          BAD_REQUEST,
          "Observation batch must contain between 1 and "
              + MAX_BATCH_SIZE + " observations");
    }

    if (observations.stream().anyMatch(Objects::isNull)) {
      throw new ResponseStatusException(
          BAD_REQUEST, "Observation batch contains a null observation");
    }

    for (Observation observation : observations) {
      if (!observation.hasTimestamp()) {
        throw new ResponseStatusException(
            BAD_REQUEST, "Every observation must have a timestamp");
      }
    }
  }

  private DescriptorValidationCache getOrBuildCache(MonitorDescriptor descriptor) {
    if (descriptor == null || descriptor.getId() == null) {
      throw new ResponseStatusException(
          BAD_REQUEST, "Monitor descriptor is required");
    }
    return validationCache.computeIfAbsent(descriptor.getId(), id -> buildCache(descriptor));
  }

  private DescriptorValidationCache buildCache(MonitorDescriptor descriptor) {
    Map<String, Set<String>> demandedContext = descriptor.getEntriesList().stream()
        .filter(e -> e.getKey() != null
            && e.getKey().startsWith("metric.")
            && e.getKey().endsWith(".demanded_context"))
        .collect(Collectors.toMap(
            e -> e.getKey().substring(7, e.getKey().length() - ".demanded_context".length()),
            e -> parseDemandedContext(e),
            (first, second) -> first
        ));

    Map<String, ValueType> metricTypes = descriptor.getMetricsList().stream()
        .collect(Collectors.toMap(
            MetricDescriptor::getName,
            MetricDescriptor::getValueType,
            (first, second) -> first
        ));

    return new DescriptorValidationCache(demandedContext, metricTypes);
  }

  private static Set<String> parseDemandedContext(ConfigurationEntry entry) {
    if (entry.getValue() == null || entry.getValue().getStringValue() == null) {
      return Set.of();
    }
    String value = entry.getValue().getStringValue();
    if (value.isBlank()) {
      return Set.of();
    }
    return java.util.Arrays.stream(value.split(","))
        .map(String::trim)
        .filter(key -> !key.isEmpty())
        .collect(java.util.stream.Collectors.toSet());
  }

  private void validateObservation(Observation obs, DescriptorValidationCache cache) {
    String metric = obs.getMetric();

    // 1. Metric must exist in descriptor
    if (!cache.metricTypes().containsKey(metric)) {
      throw new ResponseStatusException(BAD_REQUEST, 
          "Metric '" + metric + "' not defined in monitor descriptor");
    }

        // 2. Check demanded context keys
        Set<String> required = cache.demandedContext().get(metric);
        if (required != null) {
            for (String key : required) {
                boolean hasKey = obs.getContext().getEntriesList().stream()
                    .anyMatch(e -> e.getKey().equals(key) && !e.getValue().isBlank());
                if (!hasKey) {
                    throw new ResponseStatusException(BAD_REQUEST,
                        "Observation for metric '" + metric + "' missing required context: " + key);
                }
            }
        }

    // 3. Value type must match descriptor
    ValueType expected = cache.metricTypes().get(metric);
    Value.ValueCase actual = obs.getValue().getValueCase();
    if (!valueTypeMatches(expected, actual)) {
      throw new ResponseStatusException(BAD_REQUEST,
          "Metric '" + metric + "' value type mismatch: expected " + expected + ", got " + actual);
    }
  }

  private boolean valueTypeMatches(ValueType expected, Value.ValueCase actual) {
    return switch (expected) {
      case VALUE_TYPE_DOUBLE -> actual == Value.ValueCase.DOUBLE_VALUE;
      case VALUE_TYPE_INT64 -> actual == Value.ValueCase.INT_VALUE;
      case VALUE_TYPE_UINT64 -> actual == Value.ValueCase.UINT_VALUE;
      case VALUE_TYPE_BOOL -> actual == Value.ValueCase.BOOL_VALUE;
      case VALUE_TYPE_STRING -> actual == Value.ValueCase.STRING_VALUE;
      default -> false;
    };
  }

  public record BatchSaveResult(
      boolean alreadyProcessed,
      int savedCount) {
  }

  record DescriptorValidationCache(
      Map<String, Set<String>> demandedContext,
      Map<String, ValueType> metricTypes
  ) {}
}