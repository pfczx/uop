package com.platform.uop.agent;

import com.platform.uop.agent.sdk.Collector;
import com.platform.uop.collectors.DiskCollector;
import picocli.CommandLine;

import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

class AgentLauncherTest {

    private static final class CallOutcome {
        final AtomicInteger value = new AtomicInteger(Integer.MIN_VALUE);
    }

    @Test
    void commandLineWithoutRequiredOptions_returnsErrorCode() {
        CommandLine commandLine = new CommandLine(new AgentLauncher());

        int exitCode = commandLine.execute(new String[0]);

        assertThat(exitCode).isEqualTo(2);
    }

    @Test
    void commandLineHelp_returnsZero() {
        CommandLine commandLine = new CommandLine(new AgentLauncher());

        int exitCode = commandLine.execute("--help");

        assertThat(exitCode).isZero();
    }

    @Test
    void discoverCollectors_findsComponentImplementingCollectors() throws Exception {
        Method discover = AgentLauncher.class.getDeclaredMethod("discoverCollectors");
        discover.setAccessible(true);

        @SuppressWarnings("unchecked")
        List<Collector> collectors = (List<Collector>) discover.invoke(null);

        assertThat(collectors).isNotEmpty();
        assertThat(collectors).anySatisfy(collector -> assertThat(collector).isInstanceOf(DiskCollector.class));

        List<String> ids = collectors.stream().map(Collector::collectorId).toList();
        assertThat(ids).contains("disk", "sample", "custom");
        assertThat(ids).doesNotContain("broken");
    }

    @Test
    void call_returnsZero() throws Exception {
        Path tempDir = Files.createTempDirectory("agent-launcher-call");
        AgentLauncher launcher = new AgentLauncher();
        launcher.platformUrl = "localhost:1";
        launcher.registrationToken = "token";
        launcher.credentialPath = tempDir.resolve("credentials");

        CallOutcome outcome = new CallOutcome();
        Thread thread = startCall(launcher, outcome);
        finishCall(thread);

        assertThat(outcome.value.get()).isZero();
    }

    @Test
    void call_setsDebugLogLevelWhenVerbose() throws Exception {
        System.clearProperty("log.level");
        Path tempDir = Files.createTempDirectory("agent-launcher-call");
        AgentLauncher launcher = new AgentLauncher();
        launcher.platformUrl = "localhost:1";
        launcher.registrationToken = "token";
        launcher.credentialPath = tempDir.resolve("credentials");
        launcher.verbose = true;

        CallOutcome outcome = new CallOutcome();
        Thread thread = startCall(launcher, outcome);

        long deadline = System.currentTimeMillis() + 5000;
        while (!"DEBUG".equals(System.getProperty("log.level")) && System.currentTimeMillis() < deadline) {
            try {
                Thread.sleep(20);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        }
        assertThat(System.getProperty("log.level")).isEqualTo("DEBUG");

        finishCall(thread);

        assertThat(outcome.value.get()).isZero();
    }

    @Test
    void call_doesNotSetLogLevelWhenNotVerbose() throws Exception {
        System.clearProperty("log.level");
        Path tempDir = Files.createTempDirectory("agent-launcher-call");
        AgentLauncher launcher = new AgentLauncher();
        launcher.platformUrl = "localhost:1";
        launcher.registrationToken = "token";
        launcher.credentialPath = tempDir.resolve("credentials");

        CallOutcome outcome = new CallOutcome();
        Thread thread = startCall(launcher, outcome);
        finishCall(thread);

        assertThat(System.getProperty("log.level")).isNull();
        assertThat(outcome.value.get()).isZero();
    }

    @Test
    void call_acceptsPlatformUrlWithoutPort() throws Exception {
        Path tempDir = Files.createTempDirectory("agent-launcher-call");
        AgentLauncher launcher = new AgentLauncher();
        launcher.platformUrl = "localhost";
        launcher.registrationToken = "token";
        launcher.credentialPath = tempDir.resolve("credentials");

        CallOutcome outcome = new CallOutcome();
        Thread thread = startCall(launcher, outcome);
        finishCall(thread);

        assertThat(outcome.value.get()).isZero();
    }

    @Test
    void call_usesDefaultCredentialPathWhenCredentialPathIsNull() throws Exception {
        Path originalHome = Paths.get(System.getProperty("user.home"));
        Path tempDir = Files.createTempDirectory("agent-launcher-home");
        System.setProperty("user.home", tempDir.toString());
        try {
            AgentLauncher launcher = new AgentLauncher();
            launcher.platformUrl = "localhost:1";
            launcher.registrationToken = "token";

            CallOutcome outcome = new CallOutcome();
            Thread thread = startCall(launcher, outcome);
            finishCall(thread);

            assertThat(outcome.value.get()).isZero();
            assertThat(tempDir.resolve(".uop-agent").resolve("credentials")).doesNotExist();
        } finally {
            System.setProperty("user.home", originalHome.toString());
        }
    }

    private static Thread startCall(AgentLauncher launcher, CallOutcome outcome) {
        Thread thread = new Thread(() -> {
            try {
                outcome.value.set(launcher.call());
            } catch (Exception e) {
                outcome.value.set(-1);
            }
        });
        thread.start();
        return thread;
    }

    private static void finishCall(Thread thread) throws Exception {
        // Give call() time to reach the awaitTermination() loop before interrupting.
        try {
            Thread.sleep(250);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        thread.interrupt();
        thread.join(5000);
        assertThat(thread.isAlive()).as("call() thread should terminate").isFalse();
    }
}
