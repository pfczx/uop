package com.platform.uop.monitor.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import com.platform.uop.collector.CollectorRegistryService;
import com.platform.uop.collector.model.CollectorDefinition;
import com.platform.uop.monitor.dto.CreateMonitorRequest;
import com.platform.uop.monitor.dto.MonitorDescriptorStatus;
import com.platform.uop.monitor.dto.MonitorResponse;
import com.platform.uop.monitor.dto.UpdateMonitorRequest;
import com.platform.uop.monitor.service.DescriptorBuilder;
import com.platform.uop.monitor.service.MonitorService;
import com.platform.uop.proto.v1.MonitorDescriptor;

@ExtendWith(MockitoExtension.class)
class MonitorControllerTest {

  private static final UUID WORKSPACE_ID = UUID.randomUUID();
  private static final UUID MONITOR_ID = UUID.randomUUID();

  @Mock
  private MonitorService monitorService;

  @Mock
  private CollectorRegistryService registry;

  @Mock
  private DescriptorBuilder descriptorBuilder;

  @InjectMocks
  private MonitorController controller;

  @Nested
  @DisplayName("getRegistry")
  class GetRegistry {

    @Test
    @DisplayName("Should return all collectors from the registry")
    void returnsAllCollectors() {
      CollectorDefinition definition = new CollectorDefinition();
      definition.setId("disk");
      when(registry.getAll()).thenReturn(List.of(definition));

      List<CollectorDefinition> result = controller.getRegistry();

      assertThat(result).containsExactly(definition);
    }
  }

  @Nested
  @DisplayName("create")
  class Create {

    @Test
    @DisplayName("Should build descriptor from request and return 201 with response")
    void create_Success() {
      CreateMonitorRequest request = new CreateMonitorRequest("Disk Monitor", List.of("disk"));
      MonitorDescriptor built = monitorDescriptor("built-id", "Disk Monitor");
      MonitorResponse response = response();

      when(descriptorBuilder.buildDescriptor(anyString(), anyString(), anyList(), anyMap()))
          .thenReturn(built);
      when(monitorService.create(any(MonitorDescriptor.class), eq(WORKSPACE_ID)))
          .thenReturn(response);

      ResponseEntity<MonitorResponse> result =
          controller.create(WORKSPACE_ID, request);

      assertThat(result.getStatusCode()).isEqualTo(HttpStatus.CREATED);
      assertThat(result.getBody()).isEqualTo(response);

      verify(descriptorBuilder).buildDescriptor(
          eq("Disk Monitor"), anyString(), eq(List.of("disk")), anyMap());

      ArgumentCaptor<MonitorDescriptor> captor =
          ArgumentCaptor.forClass(MonitorDescriptor.class);
      verify(monitorService).create(captor.capture(), eq(WORKSPACE_ID));
      assertThat(captor.getValue()).isSameAs(built);
    }
  }

  @Nested
  @DisplayName("update")
  class Update {

    @Test
    @DisplayName("Should return 200 with the updated response")
    void update_Success() {
      MonitorDescriptor descriptor = monitorDescriptor("desc-1", "Test Monitor");
      UpdateMonitorRequest request = new UpdateMonitorRequest(descriptor);
      MonitorResponse response = response();

      when(monitorService.update(eq(request), eq(WORKSPACE_ID), eq(MONITOR_ID)))
          .thenReturn(response);

      ResponseEntity<MonitorResponse> result =
          controller.update(WORKSPACE_ID, MONITOR_ID, request);

      assertThat(result.getStatusCode()).isEqualTo(HttpStatus.OK);
      assertThat(result.getBody()).isEqualTo(response);
    }
  }

  @Nested
  @DisplayName("remove")
  class Remove {

    @Test
    @DisplayName("Should return 204 No Content and remove the monitor")
    void remove_Success() {
      ResponseEntity<Void> result =
          controller.remove(WORKSPACE_ID, MONITOR_ID);

      assertThat(result.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
      assertThat(result.getBody()).isNull();

      verify(monitorService).remove(WORKSPACE_ID, MONITOR_ID);
    }
  }

  @Nested
  @DisplayName("setActive")
  class SetActive {

    @Test
    @DisplayName("Should return 200 with the response of setActive")
    void setActive_Success() {
      MonitorResponse response = response();

      when(monitorService.setActive(eq(WORKSPACE_ID), eq(MONITOR_ID)))
          .thenReturn(response);

      ResponseEntity<MonitorResponse> result =
          controller.setActive(WORKSPACE_ID, MONITOR_ID);

      assertThat(result.getStatusCode()).isEqualTo(HttpStatus.OK);
      assertThat(result.getBody()).isEqualTo(response);
    }
  }

  @Nested
  @DisplayName("setInactive")
  class SetInactive {

    @Test
    @DisplayName("Should return 200 with the response of setInactive")
    void setInactive_Success() {
      MonitorResponse response = response();

      when(monitorService.setInactive(eq(WORKSPACE_ID), eq(MONITOR_ID)))
          .thenReturn(response);

      ResponseEntity<MonitorResponse> result =
          controller.setInactive(WORKSPACE_ID, MONITOR_ID);

      assertThat(result.getStatusCode()).isEqualTo(HttpStatus.OK);
      assertThat(result.getBody()).isEqualTo(response);
    }
  }

  @Nested
  @DisplayName("generateInstallationCommand")
  class GenerateInstallationCommand {

    @Test
    @DisplayName("Should return 200 with the installation command")
    void generateInstallationCommand_Success() {
      String command = "curl -fsSL 'http://localhost:8081/agent/install'"
          + " | sh -s -- --platform 'http://localhost:8080'"
          + " --registration-token 'registration-token'";

      when(monitorService.generateInstallationCommand(
          eq(WORKSPACE_ID), eq(MONITOR_ID))).thenReturn(command);

      ResponseEntity<String> result =
          controller.generateInstallationCommand(WORKSPACE_ID, MONITOR_ID);

      assertThat(result.getStatusCode()).isEqualTo(HttpStatus.OK);
      assertThat(result.getBody()).isEqualTo(command);
    }
  }

  @Nested
  @DisplayName("getDescriptor")
  class GetDescriptor {

    @Test
    @DisplayName("Should return the monitor descriptor")
    void getDescriptor_Success() {
      MonitorDescriptor descriptor = monitorDescriptor("desc-1", "Test Monitor");

      when(monitorService.getDescriptor(eq(WORKSPACE_ID), eq(MONITOR_ID)))
          .thenReturn(descriptor);

      MonitorDescriptor result =
          controller.getDescriptor(WORKSPACE_ID, MONITOR_ID);

      assertThat(result).isSameAs(descriptor);
    }
  }

  @Nested
  @DisplayName("getStatus")
  class GetStatus {

    @Test
    @DisplayName("Should return the monitor descriptor status")
    void getStatus_Success() {
      MonitorDescriptorStatus status =
          new MonitorDescriptorStatus(MONITOR_ID, "1.0", true, null);

      when(monitorService.getDescriptorStatus(eq(WORKSPACE_ID), eq(MONITOR_ID)))
          .thenReturn(status);

      MonitorDescriptorStatus result =
          controller.getStatus(WORKSPACE_ID, MONITOR_ID);

      assertThat(result).isEqualTo(status);
    }
  }

  private MonitorDescriptor monitorDescriptor(String id, String name) {
    return MonitorDescriptor.newBuilder()
        .setId(id)
        .setName(name)
        .setVersion("1.0")
        .setActive(true)
        .build();
  }

  private MonitorResponse response() {
    return new MonitorResponse(
        UUID.randomUUID(),
        WORKSPACE_ID,
        "A test monitor",
        "A test monitor",
        true,
        Instant.now(),
        Instant.now());
  }
}
