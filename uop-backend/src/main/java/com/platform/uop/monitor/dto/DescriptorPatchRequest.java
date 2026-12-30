package com.platform.uop.monitor.dto;

import java.util.List;
import java.util.Map;

/**
 * Request to patch a monitor descriptor's configuration entries.
 * Uses plain types instead of protobuf {@link com.platform.uop.proto.v1.ConfigurationEntry}
 * so the JSON body can be deserialized by Jackson without custom modules.
 */
public record DescriptorPatchRequest(
    List<EntryPatch> entries,
    List<String> removeKeys
) {

  public record EntryPatch(
      String key,
      String type,      // STRING, INT, LONG, DOUBLE, BOOL, STRING_LIST
      String value      // string representation of the value
  ) {
  }
}
