package com.platform.uop.unit.monitor.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.platform.uop.monitor.service.AgentConnectionService;
import com.platform.uop.proto.v1.MonitorDescriptor;
import com.platform.uop.proto.v1.PlatformMessage;

import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import io.grpc.stub.StreamObserver;

class AgentConnectionServiceSessionTest {

  private static StreamObserver<PlatformMessage> noopObserver() {
    return new StreamObserver<>() {
      @Override
      public void onNext(PlatformMessage message) {
      }

      @Override
      public void onError(Throwable throwable) {
      }

      @Override
      public void onCompleted() {
      }
    };
  }

  private static StreamObserver<PlatformMessage> throwingObserver() {
    return new StreamObserver<>() {
      @Override
      public void onNext(PlatformMessage message) {
        throw new RuntimeException("boom");
      }

      @Override
      public void onError(Throwable throwable) {
      }

      @Override
      public void onCompleted() {
      }
    };
  }

  @Test
  void send_whenOpen_forwardsMessage() {
    AgentConnectionService service = new AgentConnectionService();
    AgentConnectionService.AgentSession session =
        service.openConnection(UUID.randomUUID(), noopObserver());

    session.send(PlatformMessage.newBuilder().build());

    assertThat(session.isOpen()).isTrue();
  }

  @Test
  void sendDescriptor_whenObserverThrows_returnsFalseAndCloses() {
    AgentConnectionService service = new AgentConnectionService();
    UUID monitorId = UUID.randomUUID();
    AgentConnectionService.AgentSession session =
        service.openConnection(monitorId, throwingObserver());

    boolean sent = service.sendDescriptor(
        monitorId, MonitorDescriptor.newBuilder().setId("d").build());

    assertThat(sent).isFalse();
    assertThat(session.isOpen()).isFalse();
  }

  @Test
  void send_whenClosed_throws() {
    AgentConnectionService service = new AgentConnectionService();
    AgentConnectionService.AgentSession session =
        service.openConnection(UUID.randomUUID(), noopObserver());
    session.close(Status.UNAVAILABLE.asRuntimeException());

    assertThatThrownBy(() -> session.send(PlatformMessage.newBuilder().build()))
        .isInstanceOf(StatusRuntimeException.class);
  }

  @Test
  void close_isIdempotent() {
    AgentConnectionService service = new AgentConnectionService();
    AgentConnectionService.AgentSession session =
        service.openConnection(UUID.randomUUID(), noopObserver());

    session.close(Status.CANCELLED.asRuntimeException());
    session.close(Status.CANCELLED.asRuntimeException());

    assertThat(session.isOpen()).isFalse();
  }

  @Test
  void complete_completesAndIsIdempotent() {
    AgentConnectionService service = new AgentConnectionService();
    AgentConnectionService.AgentSession session =
        service.openConnection(UUID.randomUUID(), noopObserver());

    session.complete();
    session.complete();

    assertThat(session.isOpen()).isFalse();
  }
}