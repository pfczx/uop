package com.platform.uop.integrations.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Testcontainers;

import tools.jackson.databind.json.JsonMapper;
import com.platform.uop.AbstractPostgresIntegrationTest;
import com.platform.uop.auth.dto.LoginRequest;
import com.platform.uop.monitor.entity.Monitor;
import com.platform.uop.monitor.repository.MonitorRepository;
import com.platform.uop.proto.v1.ConfigurationEntry;
import com.platform.uop.proto.v1.ConfigurationValue;
import com.platform.uop.proto.v1.MonitorDescriptor;
import com.platform.uop.users.entity.User;
import com.platform.uop.users.enums.UserRole;
import com.platform.uop.users.enums.UserStatus;
import com.platform.uop.users.repository.UserRepository;
import com.platform.uop.workspace.entity.Workspace;
import com.platform.uop.workspace.entity.WorkspaceMember;
import com.platform.uop.workspace.enums.WorkspaceRole;
import com.platform.uop.workspace.repository.WorkspaceMemberRepository;
import com.platform.uop.workspace.repository.WorkspaceRepository;

import org.springframework.mock.web.MockHttpSession;

@Tag("e2e")
@Testcontainers
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class MonitorControllerDescriptorPatchIT extends AbstractPostgresIntegrationTest {

  @Autowired
  private MockMvc mockMvc;

  @Autowired
  private JsonMapper objectMapper;

  @Autowired
  private UserRepository userRepository;

  @Autowired
  private WorkspaceRepository workspaceRepository;

  @Autowired
  private WorkspaceMemberRepository workspaceMemberRepository;

  @Autowired
  private MonitorRepository monitorRepository;

  @Autowired
  private PasswordEncoder passwordEncoder;

  private UUID workspaceId;
  private UUID ownerId;
  private UUID memberId;
  private UUID monitorId;
  private MockHttpSession ownerSession;
  private MockHttpSession memberSession;

  @BeforeEach
  void setUp() throws Exception {
    monitorRepository.deleteAll();
    workspaceMemberRepository.deleteAll();
    workspaceRepository.deleteAll();
    userRepository.deleteAll();

    ownerId = createUser("owner@example.com", "password123", UserRole.USER, UserStatus.ACTIVE);
    memberId = createUser("member@example.com", "password123", UserRole.USER, UserStatus.ACTIVE);

    ownerSession = new MockHttpSession();
    memberSession = new MockHttpSession();

    login("owner@example.com", "password123", ownerSession);
    login("member@example.com", "password123", memberSession);

    Workspace workspace = workspaceRepository.save(new Workspace("Test Workspace", "Test Description"));
    workspaceId = workspace.getId();

    workspaceMemberRepository.saveAll(java.util.List.of(
        new WorkspaceMember(workspace, userRepository.findByEmail("owner@example.com").orElseThrow(),
            WorkspaceRole.OWNER),
        new WorkspaceMember(workspace, userRepository.findByEmail("member@example.com").orElseThrow(),
            WorkspaceRole.MEMBER)));

    Workspace ws = workspaceRepository.findById(workspaceId).orElseThrow();
    MonitorDescriptor descriptor = MonitorDescriptor.newBuilder()
        .setId("desc-1")
        .setName("Test Monitor")
        .setDescription("A test monitor")
        .setVersion("1.0")
        .setActive(true)
        .addEntries(ConfigurationEntry.newBuilder()
            .setKey("collector.disk.interval_seconds")
            .setValue(ConfigurationValue.newBuilder().setIntValue(10).build())
            .build())
        .build();
    Monitor monitor = monitorRepository.save(new Monitor(ws, descriptor));
    monitorId = monitor.getId();
  }

  private UUID createUser(String email, String password, UserRole role, UserStatus status) {
    User user = User.builder()
        .id(UUID.randomUUID())
        .email(email)
        .passwordHash(passwordEncoder.encode(password))
        .role(role)
        .status(status)
        .createdAt(Instant.now())
        .updatedAt(Instant.now())
        .build();
    return userRepository.save(user).getId();
  }

  private void login(String email, String password, MockHttpSession session) throws Exception {
    mockMvc.perform(
            org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                .post("/api/auth/login")
            .contentType(MediaType.APPLICATION_JSON)
            .content(objectMapper.writeValueAsString(new LoginRequest(email, password)))
            .session(session))
        .andExpect(status().isOk());
  }

  @Test
  @DisplayName("Should add a descriptor entry")
  void patchDescriptor_AddEntry_Success() throws Exception {
    String body = "{\"entries\":[{\"key\":\"collector.disk.min_free_percent\",\"value\":{\"doubleValue\":5.0}}]}";
    mockMvc.perform(patch("/api/v1/workspaces/{workspaceId}/monitors/{monitorId}/descriptor", workspaceId, monitorId)
            .session(ownerSession)
            .contentType(MediaType.APPLICATION_JSON)
            .content(body))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.monitorId").value(monitorId.toString()))
        .andExpect(jsonPath("$.entries", hasSize(2)))
        .andExpect(jsonPath(
            "$.entries[?(@.key=='collector.disk.min_free_percent')].value.doubleValue", contains(5.0)));
  }

  @Test
  @DisplayName("Should update a descriptor entry")
  void patchDescriptor_UpdateEntry_Success() throws Exception {
    String body = "{\"entries\":[{\"key\":\"collector.disk.interval_seconds\",\"value\":{\"intValue\":30}}]}";
    mockMvc.perform(patch("/api/v1/workspaces/{workspaceId}/monitors/{monitorId}/descriptor", workspaceId, monitorId)
            .session(ownerSession)
            .contentType(MediaType.APPLICATION_JSON)
            .content(body))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.entries", hasSize(1)))
        .andExpect(jsonPath("$.entries[0].value.intValue").value(30));
  }

  @Test
  @DisplayName("Should remove a descriptor entry")
  void patchDescriptor_RemoveEntry_Success() throws Exception {
    String body = "{\"removeKeys\":[\"collector.disk.interval_seconds\"]}";
    mockMvc.perform(patch("/api/v1/workspaces/{workspaceId}/monitors/{monitorId}/descriptor", workspaceId, monitorId)
            .session(ownerSession)
            .contentType(MediaType.APPLICATION_JSON)
            .content(body))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.entries", hasSize(0)));
  }

  @Test
  @DisplayName("Should reject patch descriptor for non-manager")
  void patchDescriptor_NonManager_Rejected() throws Exception {
    String body = "{\"entries\":[{\"key\":\"foo\",\"value\":{\"stringValue\":\"bar\"}}]}";
    mockMvc.perform(patch("/api/v1/workspaces/{workspaceId}/monitors/{monitorId}/descriptor", workspaceId, monitorId)
            .session(memberSession)
            .contentType(MediaType.APPLICATION_JSON)
            .content(body))
        .andExpect(status().isForbidden());
  }

  @Test
  @DisplayName("Should reject patch descriptor for nonexistent monitor")
  void patchDescriptor_NotFound_Rejected() throws Exception {
    String body = "{\"entries\":[]}";
    mockMvc.perform(patch("/api/v1/workspaces/{workspaceId}/monitors/{monitorId}/descriptor", workspaceId, UUID.randomUUID())
            .session(ownerSession)
            .contentType(MediaType.APPLICATION_JSON)
            .content(body))
        .andExpect(status().isNotFound());
  }

  @Test
  @DisplayName("Should reject patch descriptor with invalid JSON (400)")
  void patchDescriptor_InvalidValue_Rejected() throws Exception {
    String body = "not valid json";
    mockMvc.perform(patch("/api/v1/workspaces/{workspaceId}/monitors/{monitorId}/descriptor", workspaceId, monitorId)
            .session(ownerSession)
            .contentType(MediaType.APPLICATION_JSON)
            .content(body))
        .andExpect(status().isBadRequest());
  }

  @Test
  @DisplayName("Should create monitor with collectorConfig")
  void createMonitor_WithCollectorConfig_Success() throws Exception {
    String body = "{\"name\":\"Configured Monitor\",\"enabledCollectors\":[\"disk\"],"
        + "\"collectorConfig\":{\"disk\":{\"collector.disk.interval_seconds\":\"60\"}}}";
    mockMvc.perform(post("/api/v1/workspaces/{workspaceId}/monitors", workspaceId)
            .session(ownerSession)
            .contentType(MediaType.APPLICATION_JSON)
            .content(body))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.id").exists());
  }
}
