package com.platform.uop.integrations.e2e;

import com.platform.uop.AbstractPostgresIntegrationTest;
import com.platform.uop.agent.sdk.AgentSdk;
import com.platform.uop.agent.sdk.Collector;
import com.platform.uop.agent.sdk.CollectorConfig;
import com.platform.uop.monitor.dto.CreateMonitorRequest;
import com.platform.uop.monitor.dto.MonitorResponse;
import com.platform.uop.monitor.repository.MonitorRepository;
import com.platform.uop.monitor.service.AgentConnectionService;
import com.platform.uop.monitor.service.AgentCredentialService;
import com.platform.uop.monitor.service.AgentGrpcService;
import com.platform.uop.monitor.service.MonitorService;
import com.platform.uop.observation.repository.ObservationBatchRepository;
import com.platform.uop.observation.repository.ObservationRepository;
import com.platform.uop.proto.v1.MetricDescriptor;
import com.platform.uop.proto.v1.MetricType;
import com.platform.uop.proto.v1.MonitorDescriptor;
import com.platform.uop.proto.v1.Observation;
import com.platform.uop.proto.v1.Value;
import com.platform.uop.proto.v1.ValueType;
import com.platform.uop.workspace.repository.WorkspaceRepository;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.beans.factory.annotation.Autowired;

import io.grpc.Server;
import io.grpc.ServerBuilder;
import io.restassured.RestAssured;
import io.restassured.http.ContentType;
import io.restassured.response.Response;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.junit.jupiter.SpringExtension;
import org.junit.jupiter.api.extension.ExtendWith;

import io.grpc.Server;
import io.grpc.ServerBuilder;
import io.restassured.RestAssured;
import io.restassured.http.ContentType;
import io.restassured.response.Response;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import io.grpc.Server;
import io.grpc.ServerBuilder;
import io.restassured.RestAssured;
import io.restassured.http.ContentType;
import io.restassured.response.Response;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.junit.jupiter.SpringExtension;
import org.junit.jupiter.api.extension.ExtendWith;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Shared infrastructure for the real-agent end-to-end tests. Each concrete
 * subclass declares its own Testcontainers PostgreSQL container and runs in its
 * own Spring context (see {@code @DirtiesContext} on the subclasses) so that
 * lingering SDK reconnect threads and connection state from one test class
 * cannot corrupt the next.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ExtendWith(SpringExtension.class)
public abstract class AbstractRealAgentE2E extends AbstractPostgresIntegrationTest {

    @LocalServerPort
    protected int port;

    @Autowired
    protected MonitorService monitorService;

    @Autowired
    protected MonitorRepository monitorRepository;

    @Autowired
    protected WorkspaceRepository workspaceRepository;

    @Autowired
    protected AgentCredentialService agentCredentialService;

    @Autowired
    protected AgentConnectionService agentConnectionService;

    @Autowired
    protected AgentGrpcService agentGrpcService;

    @Autowired
    protected ObservationRepository observationRepository;

    @Autowired
    protected ObservationBatchRepository batchReceiptRepository;

    protected Server grpcServer;

    protected AgentSdk agentSdk;

    protected String adminSessionCookie;

    protected String registrationToken;

    private static Path agentCredentialsPath;

    private static Path agentCredentialsPath() {
        if (agentCredentialsPath == null) {
            try {
                agentCredentialsPath = Files.createTempFile(
                        Path.of(System.getProperty("user.home")), "uop-agent-e2e", ".credentials");
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
        return agentCredentialsPath;
    }

    @BeforeEach
    void setUpBase() throws IOException {
        RestAssured.port = port;
        RestAssured.baseURI = "http://localhost:" + port;

        // Login as admin
        adminSessionCookie = loginAsAdmin();

        // Start in-process gRPC server for agent registration
        grpcServer = ServerBuilder.forPort(0)
                .addService(agentGrpcService)
                .build()
                .start();
    }

    @AfterEach
    void tearDownBase() throws InterruptedException {
        if (agentSdk != null) {
            agentSdk.close();
            agentSdk = null;
        }
        if (grpcServer != null) {
            grpcServer.shutdown().awaitTermination();
        }
    }

    protected AgentSdk newAgent(Collector collector) {
        AgentSdk.Builder builder = AgentSdk.builder()
                .platformHost("localhost")
                .platformPort(grpcServer.getPort())
                .credentialsPath(agentCredentialsPath())
                .collector(collector);
        if (registrationToken != null) {
            builder.registrationToken(registrationToken);
        }
        return builder.build();
    }

    protected String createMonitorAndGetInstallCommand(String workspaceId) {
        MonitorDescriptor descriptor = MonitorDescriptor.newBuilder()
                .setId("disk-monitor-" + UUID.randomUUID())
                .setName("Disk Monitor")
                .setDescription("Monitors disk usage")
                .setVersion("1.0")
                .setActive(true)
                .addMetrics(MetricDescriptor.newBuilder()
                        .setName("disk.usage_percent")
                        .setValueType(ValueType.VALUE_TYPE_DOUBLE)
                        .setMetricType(MetricType.METRIC_TYPE_GAUGE)
                        .setUnit("percent")
                        .build())
                .build();

        MonitorResponse response = monitorService.create(descriptor, UUID.fromString(workspaceId));
        return monitorService.generateInstallationCommand(UUID.fromString(workspaceId), response.id());
    }

    protected UUID createMonitor(String workspaceId) {
        MonitorDescriptor descriptor = MonitorDescriptor.newBuilder()
                .setId("disk-monitor-" + UUID.randomUUID())
                .setName("Disk Monitor")
                .setDescription("Monitors disk usage")
                .setVersion("1.0")
                .setActive(true)
                .addMetrics(MetricDescriptor.newBuilder()
                        .setName("disk.usage_percent")
                        .setValueType(ValueType.VALUE_TYPE_DOUBLE)
                        .setMetricType(MetricType.METRIC_TYPE_GAUGE)
                        .setUnit("percent")
                        .build())
                .build();

        MonitorResponse response = monitorService.create(descriptor, UUID.fromString(workspaceId));
        registrationToken = agentCredentialService.createRegistrationToken(response.id());
        return response.id();
    }

    protected String createWorkspace(String name) {
        return createWorkspace(name, adminSessionCookie);
    }

    protected String createWorkspace(String name, String sessionCookie) {
        Response response = given()
            .header("Cookie", sessionCookie)
            .contentType(ContentType.JSON)
            .body("{\"name\":\"" + name + "\",\"description\":\"Test\"}")
            .when()
            .post("/api/workspaces");

        int status = response.statusCode();
        String body = response.getBody().asString();

        if (status != 201) {
            throw new AssertionError("Expected 201 but got " + status + ". Body: " + body);
        }

        String id = response.jsonPath().getString("id");
        assertThat(id).isNotNull();
        return id;
    }

    protected String loginAsAdmin() {
        String adminEmail = "admin@e2e.test";
        String password = "password123";

        // Try to create admin (will return 409 if exists)
        Response setupResponse = given()
            .contentType(ContentType.JSON)
            .body("{\"email\":\"" + adminEmail + "\",\"password\":\"" + password + "\"}")
            .when()
            .post("/api/setup/admin");

        if (setupResponse.statusCode() != 200 && setupResponse.statusCode() != 409) {
            throw new AssertionError("Setup failed with status " + setupResponse.statusCode() + ". Body: " + setupResponse.getBody().asString());
        }

        // Login
        Response response = given()
            .contentType(ContentType.JSON)
            .body("{\"email\":\"" + adminEmail + "\",\"password\":\"" + password + "\"}")
            .when()
            .post("/api/auth/login");

        if (response.statusCode() != 200) {
            throw new AssertionError("Login failed with status " + response.statusCode() + ". Body: " + response.getBody().asString());
        }

        response = response.then().extract().response();
        String cookie = response.getCookie("JSESSIONID");
        if (cookie != null) {
            return "JSESSIONID=" + cookie;
        }
        throw new IllegalStateException("No JSESSIONID cookie found");
    }

    private String extractRegistrationToken(String installCommand) {
        java.util.regex.Pattern pattern = java.util.regex.Pattern.compile(
                "--registration-token\\s+['\"]?(\\S+?)['\"]?(\\s|$)");
        java.util.regex.Matcher matcher = pattern.matcher(installCommand);
        if (matcher.find()) {
            return matcher.group(1);
        }
        return null;
    }

    // Test collector that generates sample metrics using the real SDK Collector contract.
    protected static class TestCollector implements Collector {
        private final AtomicInteger collectCount = new AtomicInteger(0);
        private final java.util.Set<String> metrics = new java.util.concurrent.ConcurrentSkipListSet<>();
        private volatile boolean running = false;

        TestCollector(String... metricNames) {
            metrics.addAll(java.util.Arrays.asList(metricNames));
        }

        @Override
        public String collectorId() {
            return "test-collector";
        }

        @Override
        public List<MetricDescriptor> getDescriptors() {
            return metrics.stream()
                    .map(name -> MetricDescriptor.newBuilder()
                            .setName(name)
                            .setValueType(ValueType.VALUE_TYPE_DOUBLE)
                            .setMetricType(MetricType.METRIC_TYPE_GAUGE)
                            .setUnit("percent")
                            .build())
                    .toList();
        }

        @Override
        public java.time.Duration getInterval() {
            return java.time.Duration.ofMillis(500);
        }

        @Override
        public List<Observation> collect() {
            running = true;
            collectCount.incrementAndGet();
            return metrics.stream()
                    .map(name -> Observation.newBuilder()
                            .setMetric(name)
                            .setValue(Value.newBuilder().setDoubleValue(Math.random() * 100).build())
                            .setTimestamp(com.google.protobuf.util.Timestamps
                                    .fromMillis(System.currentTimeMillis()))
                            .build())
                    .toList();
        }

        @Override
        public void initialize(CollectorConfig config) {
            // Noop
        }

        public int getObservationsSent() {
            return collectCount.get();
        }

        public boolean isRunning() {
            return running;
        }
    }
}