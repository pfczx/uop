package com.platform.uop.observation.dto;

import com.platform.uop.observation.entity.ObservationEntity;
import com.platform.uop.proto.v1.Observation;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

public record ObservationResponse(
    UUID id,
    String metric,
    Object value,
    String valueType,
    Map<String, String> context,
    Instant observedAt) {

  public static ObservationResponse from(ObservationEntity entity) {
    Observation obs = entity.getObservation();

    Map<String, String> context = new LinkedHashMap<>();
    for (var entry : obs.getContext().getEntriesList()) {
      context.put(entry.getKey(), entry.getValue());
    }

    return new ObservationResponse(
        entity.getId(),
        obs.getMetric(),
        extractValue(obs.getValue()),
        valueTypeName(obs.getValue()),
        context,
        entity.getObservedAt());
  }

  private static Object extractValue(com.platform.uop.proto.v1.Value value) {
    return switch (value.getValueCase()) {
      case INT_VALUE -> value.getIntValue();
      case UINT_VALUE -> value.getUintValue();
      case DOUBLE_VALUE -> value.getDoubleValue();
      case BOOL_VALUE -> value.getBoolValue();
      case STRING_VALUE -> value.getStringValue();
      default -> null;
    };
  }

  private static String valueTypeName(com.platform.uop.proto.v1.Value value) {
    return switch (value.getValueCase()) {
      case INT_VALUE -> "int64";
      case UINT_VALUE -> "uint64";
      case DOUBLE_VALUE -> "double";
      case BOOL_VALUE -> "bool";
      case STRING_VALUE -> "string";
      default -> "unknown";
    };
  }
}
