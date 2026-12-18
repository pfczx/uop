package com.platform.uop.integrations.e2e;

import com.platform.uop.monitor.entity.Monitor;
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

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.utility.DockerImageName;

import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static org.awaitility.Awaitility.await;
import static org.assertj.core.api.Assertions.assertThat;

import com.platform.uop.AbstractPostgresIntegrationTest;
import com.platform.uop.IntegrationTest;

@IntegrationTest
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@Tag("e2e")
class RealAgentRegistersE2ETest extends AbstractRealAgentE2E {

    @Container
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>(
        DockerImageName.parse("postgres:17"))
        .withDatabaseName("uop")
        .withUsername("postgres")
        .withPassword("postgres");

    @DynamicPropertySource
    static void configureProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
    }

    @Autowired
    protected MonitorRepository monitorRepository;

    @Autowired
    protected WorkspaceRepository workspaceRepository;

    @Autowired
    protected ObservationRepository observationRepository;

    private UUID workspaceId;
    private UUID monitorId;

    @BeforeEach
    void setUpTest() {
        // Create workspace and monitor
        workspaceId = UUID.fromString(createWorkspace("Test Workspace"));
        monitorId = createMonitor(workspaceId.toString());
    }

    @Test
    void realAgent_registersAndSendsObservations() {
        TestCollector testCollector = new TestCollector("disk.usage_percent");
        agentSdk = newAgent(testCollector);
        agentSdk.start();

        // Wait for registration and first observations.
        await().atMost(120, TimeUnit.SECONDS).untilAsserted(
            () -> assertThat(testCollector.getObservationsSent()).isGreaterThan(0));

        // Wait for observations to be persisted.
        await().atMost(120, TimeUnit.SECONDS).untilAsserted(() -> {
            var observations = observationRepository.findAllByMonitor_IdOrderByObservedAtDesc(
                monitorId, org.springframework.data.domain.PageRequest.of(0, 100));
            assertThat(observations.getTotalElements()).isGreaterThan(0);
        });

        var savedObservations = observationRepository.findAllByMonitor_IdOrderByObservedAtDesc(
            monitorId, org.springframework.data.domain.PageRequest.of(0, 100));

        boolean hasDiskMetric = savedObservations.getContent().stream()
            .anyMatch(o -> "disk.usage_percent".equals(o.getObservation().getMetric())
                && o.getObservation().getValue() != null);
        assertThat(hasDiskMetric).isTrue();

        agentSdk.close();
        agentSdk = null;
    }
}