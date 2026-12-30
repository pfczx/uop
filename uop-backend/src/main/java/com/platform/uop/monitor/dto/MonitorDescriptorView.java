package com.platform.uop.monitor.dto;

import com.platform.uop.proto.v1.ConfigurationEntry;
import com.platform.uop.proto.v1.ConfigurationValue;
import com.platform.uop.proto.v1.MonitorDescriptor;
import java.util.List;

/**
 * Clean JSON view of a monitor descriptor for the frontend: the descriptor
 * metrics (name, metric type, value type, unit) plus the configuration
 * entries (demanded context, group-by defaults, collector config).
 */
public record MonitorDescriptorView(
    String id,
    String name,
    String description,
    String version,
    boolean active,
    List<MetricView> metrics,
    List<EntryView> entries) {

  public static MonitorDescriptorView from(MonitorDescriptor descriptor) {
    return new MonitorDescriptorView(
        descriptor.getId(),
        descriptor.getName(),
        descriptor.getDescription(),
        descriptor.getVersion(),
        descriptor.getActive(),
        descriptor.getMetricsList().stream()
            .map(metric -> new MetricView(
                metric.getName(),
                metric.getDescription(),
                metric.getMetricType().name(),
                metric.getValueType().name(),
                metric.getUnit()))
            .toList(),
        descriptor.getEntriesList().stream()
            .map(MonitorDescriptorView::toEntryView)
            .toList());
  }

  private static EntryView toEntryView(ConfigurationEntry entry) {
    ConfigurationValue value = entry.getValue();
    String type = value.getValueCase().name();
    String text = switch (value.getValueCase()) {
      case STRING_VALUE -> value.getStringValue();
      case INT_VALUE -> String.valueOf(value.getIntValue());
      case UINT_VALUE -> String.valueOf(value.getUintValue());
      case DOUBLE_VALUE -> String.valueOf(value.getDoubleValue());
      case BOOL_VALUE -> String.valueOf(value.getBoolValue());
      default -> null;
    };
    return new EntryView(entry.getKey(), type, text);
  }

  public record MetricView(
      String name,
      String description,
      String metricType,
      String valueType,
      String unit) {
  }

  public record EntryView(
      String key,
      String type,
      String value) {
  }
}
