package com.platform.uop.agent;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import java.nio.file.Path;

import org.junit.jupiter.api.Test;

import com.platform.uop.agent.sdk.AgentSdk;

class AgentLauncherTest {

  private static AgentLauncher launcherWith(AgentSdk agent) {
    return new AgentLauncher() {
      @Override
      protected AgentSdk createAgent(String host, int port, Path credPath) {
        return agent;
      }
    };
  }

  @Test
  void call_startsAndAwaitsAgent() throws Exception {
    AgentSdk agent = mock(AgentSdk.class);
    AgentLauncher launcher = launcherWith(agent);
    launcher.platformUrl = "localhost:8080";
    launcher.registrationToken = "token";

    Integer exitCode = launcher.call();

    assertEquals(0, exitCode);
    verify(agent).start();
    verify(agent).awaitTermination();
  }

  @Test
  void call_withoutPort_usesDefaultPort() throws Exception {
    AgentSdk agent = mock(AgentSdk.class);
    AgentLauncher launcher = launcherWith(agent);
    launcher.platformUrl = "localhost";

    Integer exitCode = launcher.call();

    assertEquals(0, exitCode);
    verify(agent).start();
  }

  @Test
  void call_verboseEnablesDebugLogging() throws Exception {
    String previous = System.getProperty("log.level");
    try {
      AgentSdk agent = mock(AgentSdk.class);
      AgentLauncher launcher = launcherWith(agent);
      launcher.platformUrl = "localhost:9090";
      launcher.verbose = true;

      launcher.call();

      assertEquals("DEBUG", System.getProperty("log.level"));
    } finally {
      if (previous == null) {
        System.clearProperty("log.level");
      } else {
        System.setProperty("log.level", previous);
      }
    }
  }

  @Test
  void createAgent_buildsSdkFromFields() {
    AgentLauncher launcher = new AgentLauncher();
    launcher.platformUrl = "localhost:1234";
    launcher.registrationToken = "tok";

    AgentSdk sdk = launcher.createAgent("localhost", 1234, Path.of("/tmp/cred"));

    assertNotNull(sdk);
    assertFalse(sdk.isRunning());
  }
}