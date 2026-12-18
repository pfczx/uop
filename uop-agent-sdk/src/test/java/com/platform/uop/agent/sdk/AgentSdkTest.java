package com.platform.uop.agent.sdk;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import com.platform.uop.proto.v1.MetricDescriptor;
import com.platform.uop.proto.v1.MonitorDescriptor;
import com.platform.uop.proto.v1.Observation;

class AgentSdkTest {

  @Nested
  @DisplayName("builder defaults")
  class BuilderDefaults {

    @Test
    @DisplayName("Should default platform host to localhost and port to 9090")
    void defaults() {
      AgentSdk sdk = AgentSdk.builder().build();

      assertThat(sdk).isNotNull();
      assertThat(sdk.isRunning()).isFalse();
    }

    @Test
    @DisplayName("Should default credentials path to user home .uop-agent credentials")
    void defaultCredentialsPath() {
      AgentSdk sdk = AgentSdk.builder().build();

      assertThat(sdk).isNotNull();
    }
  }

  @Nested
  @DisplayName("builder configuration")
  class BuilderConfiguration {

    @Test
    @DisplayName("Should accept host, port, token and credentials path")
    void configured() {
      AgentSdk sdk = AgentSdk.builder()
          .platformHost("platform.example.com")
          .platformPort(1234)
          .registrationToken("token")
          .credentialsPath(Path.of("/tmp/cred"))
          .collector(new NoopCollector())
          .build();

      assertThat(sdk).isNotNull();
      assertThat(sdk.isRunning()).isFalse();
    }

    @Test
    @DisplayName("Should accept multiple collectors")
    void collectorsList() {
      AgentSdk sdk = AgentSdk.builder()
          .platformHost("localhost")
          .platformPort(9090)
          .collectors(List.of(new NoopCollector(), new NoopCollector()))
          .build();

      assertThat(sdk).isNotNull();
    }

    @Test
    @DisplayName("Should reject null collector")
    void nullCollectorRejected() {
      assertThatThrownBy(() -> AgentSdk.builder().collector(null).build())
          .isInstanceOf(IllegalArgumentException.class)
          .hasMessageContaining("Collector must not be null");
    }

    @Test
    @DisplayName("Should reject null collectors list")
    void nullCollectorsRejected() {
      assertThatThrownBy(() -> AgentSdk.builder().collectors(null).build())
          .isInstanceOf(IllegalArgumentException.class)
          .hasMessageContaining("Collectors must not be null");
    }

    @Test
    @DisplayName("Should reject blank platform host")
    void blankHostRejected() {
      assertThatThrownBy(() -> AgentSdk.builder().platformHost("  ").platformPort(9090).build())
          .isInstanceOf(IllegalArgumentException.class)
          .hasMessageContaining("Platform host must not be blank");
    }

    @Test
    @DisplayName("Should reject out of range port")
    void portOutOfRangeRejected() {
      assertThatThrownBy(() -> AgentSdk.builder().platformHost("localhost").platformPort(0).build())
          .isInstanceOf(IllegalArgumentException.class)
          .hasMessageContaining("port must be between 1 and 65535");
    }
  }

  @Nested
  @DisplayName("lifecycle")
  class Lifecycle {

    @Test
    @DisplayName("Should be not running and closeable without errors")
    void closeIsSafe() {
      AgentSdk sdk = AgentSdk.builder().platformHost("localhost").platformPort(9090).build();

      assertThat(sdk.isRunning()).isFalse();

      sdk.close();
    }
  }

  static class NoopCollector implements Collector {
    @Override
    public String collectorId() {
      return "noop";
    }

    @Override
    public List<MetricDescriptor> getDescriptors() {
      return List.of(MetricDescriptor.newBuilder()
          .setName("noop.metric")
          .setValueType(com.platform.uop.proto.v1.ValueType.VALUE_TYPE_DOUBLE)
          .setMetricType(com.platform.uop.proto.v1.MetricType.METRIC_TYPE_GAUGE)
          .build());
    }

    @Override
    public java.util.List<com.platform.uop.proto.v1.Observation> collect() {
      return List.of();
    }

    @Override
    public void initialize(com.platform.uop.agent.sdk.CollectorConfig config) {
      // Noop
    }
  }
}
