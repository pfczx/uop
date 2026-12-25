package com.platform.uop.demo.controller;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import com.platform.uop.monitor.entity.Monitor;
import com.platform.uop.monitor.repository.AgentCredentialRepository;
import com.platform.uop.monitor.repository.MonitorRepository;
import com.platform.uop.monitor.service.AgentCredentialService;
import com.platform.uop.proto.v1.MetricDescriptor;
import com.platform.uop.proto.v1.MetricType;
import com.platform.uop.proto.v1.MonitorDescriptor;
import com.platform.uop.proto.v1.Observation;
import com.platform.uop.proto.v1.ObservationBatch;
import com.platform.uop.proto.v1.ValueType;
import com.platform.uop.observation.entity.ObservationEntity;
import com.platform.uop.observation.repository.ObservationBatchRepository;
import com.platform.uop.observation.repository.ObservationRepository;
import com.platform.uop.observation.service.ObservationService;
import com.platform.uop.users.entity.User;
import com.platform.uop.users.enums.UserRole;
import com.platform.uop.users.enums.UserStatus;
import com.platform.uop.users.repository.UserRepository;
import com.platform.uop.workspace.entity.Workspace;
import com.platform.uop.workspace.repository.WorkspaceMemberRepository;
import com.platform.uop.workspace.repository.WorkspaceRepository;

import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;

@Profile("dev")
@RestController
@RequestMapping("/api/dev")
@RequiredArgsConstructor
public class DevController {

  private static final int MAX_AGENT_LOG_LINES = 1000;

  private final UserRepository userRepository;
  private final WorkspaceRepository workspaceRepository;
  private final WorkspaceMemberRepository memberRepository;
  private final MonitorRepository monitorRepository;
  private final AgentCredentialRepository credentialRepository;
  private final ObservationRepository observationRepository;
  private final ObservationBatchRepository batchRepository;
  private final ObservationService observationService;
  private final AgentCredentialService agentCredentialService;
  private final PasswordEncoder passwordEncoder;

  @Value("${app.grpc.host:localhost}")
  private String grpcHost;

  @Value("${app.grpc.port:9090}")
  private int grpcPort;

  private Process agentProcess;
  private volatile UUID agentMonitorId;
  private volatile String agentStatus = "stopped";
  private Path agentCredentialDir;
  private final ConcurrentLinkedDeque<String> agentLog = new ConcurrentLinkedDeque<>();

  @GetMapping("/status")
  public ResponseEntity<DevStatus> status() {
    return ResponseEntity.ok(new DevStatus(
        userRepository.count(),
        workspaceRepository.count(),
        monitorRepository.count(),
        batchRepository.count()));
  }

  @GetMapping("/ping")
  public ResponseEntity<String> ping() {
    return ResponseEntity.ok("pong");
  }

  @DeleteMapping("/clear")
  @Transactional
  public ResponseEntity<Void> clearDatabase() {
    stopAgentProcess();
    observationRepository.deleteAll();
    batchRepository.deleteAll();
    credentialRepository.deleteAll();
    monitorRepository.deleteAll();
    memberRepository.deleteAll();
    workspaceRepository.deleteAll();
    userRepository.deleteAll();
    return ResponseEntity.noContent().build();
  }

  @PostMapping("/users")
  public ResponseEntity<UserDto> addUser(
      @RequestParam String email,
      @RequestParam String password,
      @RequestParam(defaultValue = "USER") String role) {

    User user = User.builder()
        .id(UUID.randomUUID())
        .email(email)
        .passwordHash(passwordEncoder.encode(password))
        .role(UserRole.valueOf(role))
        .status(UserStatus.ACTIVE)
        .createdAt(Instant.now())
        .updatedAt(Instant.now())
        .build();

    User saved = userRepository.save(user);
    return ResponseEntity.ok(new UserDto(saved.getId(), saved.getEmail(), saved.getRole().name(), saved.getStatus().name()));
  }

  @GetMapping("/users")
  public ResponseEntity<List<UserDto>> listUsers() {
    List<UserDto> users = userRepository.findAll().stream()
        .map(u -> new UserDto(u.getId(), u.getEmail(), u.getRole().name(), u.getStatus().name()))
        .toList();
    return ResponseEntity.ok(users);
  }

  @PostMapping("/workspaces")
  public ResponseEntity<WorkspaceDto> addWorkspace(
      @RequestParam String name,
      @RequestParam(required = false) String description) {

    Workspace ws = workspaceRepository.save(new Workspace(name, description));
    return ResponseEntity.ok(new WorkspaceDto(ws.getId(), ws.getName(), ws.getDescription()));
  }

  @GetMapping("/workspaces")
  public ResponseEntity<List<WorkspaceDto>> listWorkspaces() {
    List<WorkspaceDto> workspaces = workspaceRepository.findAll().stream()
        .map(w -> new WorkspaceDto(w.getId(), w.getName(), w.getDescription()))
        .toList();
    return ResponseEntity.ok(workspaces);
  }

  @PostMapping("/monitors")
  public ResponseEntity<MonitorDto> addMonitor(
      @RequestParam UUID workspaceId,
      @RequestParam String name) {

    Workspace workspace = workspaceRepository.findById(workspaceId)
        .orElseThrow(() -> new IllegalArgumentException("Workspace not found"));

    Monitor monitor = monitorRepository.save(
        new Monitor(workspace, diskMonitorDescriptor(name)));
    String token = agentCredentialService.createRegistrationToken(monitor.getId());

    return ResponseEntity.ok(new MonitorDto(
        monitor.getId(),
        monitor.getWorkspace().getId(),
        monitor.getDescriptor().getName(),
        monitor.getDescriptor().getActive(),
        token,
        monitor.getDescriptor().getName()));
  }

  @GetMapping("/monitors")
  public ResponseEntity<List<MonitorDto>> listMonitors() {
    List<MonitorDto> monitors = monitorRepository.findAll().stream()
        .map(m -> new MonitorDto(
            m.getId(),
            m.getWorkspace().getId(),
            m.getDescriptor().getName(),
            m.getDescriptor().getActive(),
            null,
            m.getDescriptor().getName()))
        .toList();
    return ResponseEntity.ok(monitors);
  }

  @GetMapping("/observations/{monitorId}")
  public ResponseEntity<List<ObservationDto>> listObservations(
      @PathVariable UUID monitorId) {

    Page<ObservationEntity> page = observationService.findByMonitor(
        monitorId, PageRequest.of(0, 100, Sort.by("observedAt").descending()));

    List<ObservationDto> dtos = page.getContent().stream()
        .map(e -> new ObservationDto(
            e.getId(),
            e.getObservation().getMetric(),
            extractValue(e.getObservation().getValue()),
            valueTypeName(e.getObservation().getValue()),
            e.getObservedAt()))
        .toList();

    return ResponseEntity.ok(dtos);
  }

  @PostMapping("/observations/send")
  public ResponseEntity<ObservationResult> sendObservation(
      @RequestParam UUID monitorId,
      @RequestParam String metric,
      @RequestParam(defaultValue = "42.0") double value) {

    Monitor monitor = monitorRepository.findById(monitorId)
        .orElseThrow(() -> new IllegalArgumentException("Monitor not found"));

    com.platform.uop.proto.v1.Value obsValue = com.platform.uop.proto.v1.Value.newBuilder().setDoubleValue(value).build();

    Observation obs = Observation.newBuilder()
        .setMetric(metric)
        .setValue(obsValue)
        .setTimestamp(com.google.protobuf.Timestamp.newBuilder()
            .setSeconds(Instant.now().getEpochSecond())
            .build())
        .build();

    ObservationBatch batch = ObservationBatch.newBuilder()
        .setBatchId("dev-batch-" + UUID.randomUUID())
        .addObservations(obs)
        .build();

    var result = observationService.saveBatch(monitorId, batch.getBatchId(), batch.getObservationsList());

    return ResponseEntity.ok(new ObservationResult(
        result.alreadyProcessed(),
        result.savedCount(),
        batch.getBatchId()));
  }

  @PostMapping("/observations/bulk")
  public ResponseEntity<BulkObservationResult> sendBulkObservations(
      @RequestParam UUID monitorId,
      @RequestParam(defaultValue = "1") int batches,
      @RequestParam(defaultValue = "100") int observationsPerBatch,
      @RequestParam(defaultValue = "cpu.usage") String metric,
      @RequestParam(defaultValue = "fixed") String mode,
      @RequestParam(required = false) Double minValue,
      @RequestParam(required = false) Double maxValue) {

    Monitor monitor = monitorRepository.findById(monitorId)
        .orElseThrow(() -> new IllegalArgumentException("Monitor not found"));

    int totalSaved = 0;
    int totalBatches = 0;

    boolean random = "random".equalsIgnoreCase(mode);
    double min = random && minValue != null ? minValue : 0;
    double max = random && maxValue != null ? maxValue : 100;

    for (int b = 0; b < batches; b++) {
      String batchId = "dev-bulk-" + UUID.randomUUID();

      ObservationBatch.Builder batchBuilder = ObservationBatch.newBuilder().setBatchId(batchId);

      for (int o = 0; o < observationsPerBatch; o++) {
        double value = random
            ? ThreadLocalRandom.current().nextDouble(min, max)
            : (minValue != null ? minValue : 42.0);
        com.platform.uop.proto.v1.Value obsValue = com.platform.uop.proto.v1.Value.newBuilder().setDoubleValue(value).build();

        Observation obs = Observation.newBuilder()
            .setMetric(metric)
            .setValue(obsValue)
            .setTimestamp(com.google.protobuf.Timestamp.newBuilder()
                .setSeconds(Instant.now().getEpochSecond())
                .build())
            .build();

        batchBuilder.addObservations(obs);
      }

      var result = observationService.saveBatch(
          monitorId, batchId, batchBuilder.build().getObservationsList());

      if (!result.alreadyProcessed()) {
        totalSaved += result.savedCount();
        totalBatches++;
      }
    }

    return ResponseEntity.ok(new BulkObservationResult(
        totalBatches, totalSaved));
  }

  @GetMapping("/agents/{monitorId}/token")
  public ResponseEntity<AgentTokenDto> registrationToken(@PathVariable UUID monitorId) {
    String token = agentCredentialService.createRegistrationToken(monitorId);
    return ResponseEntity.ok(new AgentTokenDto(monitorId, token));
  }

  // ---- Agent lifecycle (dev only) ----

  @PostMapping("/agents/start")
  public ResponseEntity<AgentStartResult> startAgent(
      @RequestParam(required = false) UUID monitorId) {

    synchronized (this) {
      if (isAgentRunning()) {
        return ResponseEntity.ok(new AgentStartResult(
            agentMonitorId, null, agentProcess.pid(), "already-running"));
      }

      Monitor monitor = resolveMonitor(monitorId);
      String token = agentCredentialService.createRegistrationToken(monitor.getId());
      Path jar = resolveAgentJar();

      try {
        agentCredentialDir = Files.createTempDirectory("uop-dev-agent-");
        Path credentialFile = agentCredentialDir.resolve("credentials");
        Files.deleteIfExists(credentialFile);

        ProcessBuilder builder = new ProcessBuilder(
            "java", "-jar", jar.toAbsolutePath().toString(),
            "--platform", grpcHost + ":" + grpcPort,
            "--token", token,
            "--cred-path", credentialFile.toString());
        builder.directory(Path.of(System.getProperty("user.dir")).toFile());
        builder.redirectErrorStream(true);

        agentProcess = builder.start();
        agentMonitorId = monitor.getId();
        agentStatus = "running";
        logAgentLine("[dev] started agent pid=" + agentProcess.pid()
            + " monitor=" + monitor.getId() + " -> " + grpcHost + ":" + grpcPort);
        startAgentLogReader(agentProcess);

        return ResponseEntity.ok(new AgentStartResult(
            monitor.getId(), token, agentProcess.pid(), "started"));
      } catch (IOException exception) {
        agentStatus = "error";
        logAgentLine("[dev] failed to start agent: " + exception.getMessage());
        throw new ResponseStatusException(
            HttpStatus.INTERNAL_SERVER_ERROR,
            "Failed to start agent: " + exception.getMessage());
      }
    }
  }

  @PostMapping("/agents/stop")
  public ResponseEntity<AgentStatus> stopAgent() {
    synchronized (this) {
      stopAgentProcess();
      return ResponseEntity.ok(agentStatus(false, null, agentMonitorId, "stopped"));
    }
  }

  @GetMapping("/agents/status")
  public ResponseEntity<AgentStatus> agentStatus() {
    boolean running = isAgentRunning();
    return ResponseEntity.ok(agentStatus(
        running,
        running ? agentProcess.pid() : null,
        agentMonitorId,
        running ? "running" : "stopped"));
  }

  @GetMapping("/agents/logs")
  public ResponseEntity<List<String>> agentLogs() {
    return ResponseEntity.ok(new ArrayList<>(agentLog));
  }

  @PreDestroy
  void stopAgentOnShutdown() {
    stopAgentProcess();
  }

  private boolean isAgentRunning() {
    return agentProcess != null && agentProcess.isAlive();
  }

  private void stopAgentProcess() {
    if (agentProcess != null) {
      if (agentProcess.isAlive()) {
        agentProcess.destroy();
        try {
          if (!agentProcess.waitFor(5, TimeUnit.SECONDS)) {
            agentProcess.destroyForcibly();
          }
        } catch (InterruptedException exception) {
          Thread.currentThread().interrupt();
          agentProcess.destroyForcibly();
        }
        logAgentLine("[dev] stopped agent");
      }
      agentProcess = null;
    }
    agentStatus = "stopped";
    cleanupAgentCredentialDir();
  }

  private void cleanupAgentCredentialDir() {
    if (agentCredentialDir == null) {
      return;
    }
    try (Stream<Path> paths = Files.walk(agentCredentialDir)) {
      paths.sorted(Comparator.reverseOrder()).forEach(path -> {
        try {
          Files.deleteIfExists(path);
        } catch (IOException exception) {
          // Ignore cleanup failures; the directory is best-effort.
        }
      });
    } catch (IOException exception) {
      // Ignore cleanup failures; the directory is best-effort.
    }
    agentCredentialDir = null;
  }

  private void startAgentLogReader(Process process) {
    Thread thread = new Thread(() -> {
      try (BufferedReader reader = new BufferedReader(
          new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
        String line;
        while ((line = reader.readLine()) != null) {
          logAgentLine(line);
        }
      } catch (IOException ignored) {
        // Stream closed when the process exits.
      } finally {
        logAgentLine("[dev] agent process exited");
        agentStatus = "stopped";
      }
    }, "dev-agent-log");
    thread.setDaemon(true);
    thread.start();
  }

  private void logAgentLine(String line) {
    agentLog.addLast(line);
    while (agentLog.size() > MAX_AGENT_LOG_LINES) {
      agentLog.removeFirst();
    }
  }

  private Monitor resolveMonitor(UUID monitorId) {
    if (monitorId != null) {
      return monitorRepository.findById(monitorId)
          .orElseThrow(() -> new ResponseStatusException(
              HttpStatus.NOT_FOUND, "Monitor not found"));
    }

    List<Monitor> monitors = monitorRepository.findAll();
    if (!monitors.isEmpty()) {
      return monitors.get(0);
    }

    Workspace workspace = workspaceRepository.save(
        new Workspace("Demo Workspace", "Auto-created for the agent demo"));
    return monitorRepository.save(
        new Monitor(workspace, diskMonitorDescriptor("Demo Monitor")));
  }

  private Path resolveAgentJar() {
    String configured = System.getProperty("app.dev.agent-jar");
    if (configured != null && !configured.isBlank()) {
      Path path = Path.of(configured);
      if (Files.isRegularFile(path)) {
        return path.toAbsolutePath();
      }
    }

    String userDir = System.getProperty("user.dir");
    List<Path> directories = List.of(
        Path.of("uop-agent", "target"),
        Path.of("..", "uop-agent", "target"),
        Path.of(userDir, "uop-agent", "target"),
        Path.of(userDir, "..", "uop-agent", "target"));

    for (Path directory : directories) {
      if (!Files.isDirectory(directory)) {
        continue;
      }
      try (Stream<Path> files = Files.list(directory)) {
        var jar = files
            .filter(path -> path.getFileName().toString().startsWith("uop-agent-"))
            .filter(path -> path.getFileName().toString().endsWith(".jar"))
            .filter(path -> !path.getFileName().toString().contains("original"))
            .max(Comparator.comparing(path -> path.getFileName().toString()));
        if (jar.isPresent()) {
          return jar.get().toAbsolutePath();
        }
      } catch (IOException ignored) {
        // Try the next candidate directory.
      }
    }

    throw new ResponseStatusException(
        HttpStatus.BAD_REQUEST,
        "Agent jar not found. Build it with: ./mvnw -pl uop-agent -am package -DskipTests");
  }

  private static MonitorDescriptor diskMonitorDescriptor(String name) {
    return MonitorDescriptor.newBuilder()
        .setId(UUID.randomUUID().toString())
        .setName(name)
        .setDescription("Dev monitor collecting disk metrics")
        .setVersion("1.0")
        .setActive(true)
        .addMetrics(metric("disk.usage_percent", ValueType.VALUE_TYPE_DOUBLE, "percent"))
        .addMetrics(metric("disk.free_bytes", ValueType.VALUE_TYPE_INT64, "bytes"))
        .addMetrics(metric("disk.total_bytes", ValueType.VALUE_TYPE_INT64, "bytes"))
        .build();
  }

  private static MetricDescriptor metric(
      String name,
      ValueType valueType,
      String unit) {
    return MetricDescriptor.newBuilder()
        .setName(name)
        .setDescription(name)
        .setValueType(valueType)
        .setMetricType(MetricType.METRIC_TYPE_GAUGE)
        .setUnit(unit)
        .build();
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

  private static AgentStatus agentStatus(
      boolean running,
      Long pid,
      UUID monitorId,
      String status) {
    return new AgentStatus(running, pid, monitorId, status);
  }

  // ---- DTOs ----

  public record DevStatus(long users, long workspaces, long monitors, long observationBatches) {}

  public record ObservationDto(UUID id, String metric, Object value, String valueType, Instant observedAt) {}

  public record UserDto(UUID id, String email, String role, String status) {}
  public record WorkspaceDto(UUID id, String name, String description) {}
  public record MonitorDto(UUID id, UUID workspaceId, String name, boolean active, String registrationToken, String descriptorName) {}
  public record ObservationResult(boolean alreadyProcessed, int savedCount, String batchId) {}
  public record BulkObservationResult(int batches, int totalObservations) {}
  public record AgentTokenDto(UUID monitorId, String registrationToken) {}
  public record AgentStartResult(UUID monitorId, String registrationToken, Long pid, String status) {}
  public record AgentStatus(boolean running, Long pid, UUID monitorId, String status) {}
}