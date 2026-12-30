package com.platform.uop.monitor.controller;

import com.platform.uop.monitor.service.AgentCredentialService;
import com.platform.uop.workspace.security.WorkspaceSecurity;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * Serves the built standalone agent JAR for monitor onboarding.
 *
 * Two access paths:
 * 1. Anonymous with a still-valid registration token for THIS monitor —
 *    the same token the generated install command carries, so a fresh
 *    machine can download the jar before the agent consumes the token
 *    during gRPC registration.
 * 2. Authenticated session of a workspace manager (canManageMembers).
 *
 * SecurityConfig permits this exact route and this controller performs
 * both checks itself.
 *
 * The install script itself is a public static resource served by Boot
 * at /install-agent.sh (copied from the repo root at build time).
 */
@RestController
public class AgentDistributionController {

  private final AgentCredentialService agentCredentialService;
  private final WorkspaceSecurity workspaceSecurity;

  public AgentDistributionController(
      AgentCredentialService agentCredentialService,
      WorkspaceSecurity workspaceSecurity) {
    this.agentCredentialService = agentCredentialService;
    this.workspaceSecurity = workspaceSecurity;
  }

  @GetMapping("/api/v1/workspaces/{workspaceId}/monitors/{monitorId}/agent/jar")
  public ResponseEntity<Resource> agentJar(
      @PathVariable UUID workspaceId,
      @PathVariable UUID monitorId,
      @RequestParam(name = "token", required = false) String token) {

    // Path 1: fresh machine onboarding — token from the install command.
    if (token != null
        && agentCredentialService.isValidRegistrationToken(monitorId, token)) {
      return serveJar();
    }

    // Path 2: logged-in workspace manager.
    Authentication authentication =
        SecurityContextHolder.getContext().getAuthentication();
    if (authentication != null
        && authentication.isAuthenticated()
        && !"anonymousUser".equals(authentication.getPrincipal())
        && workspaceSecurity.canManageMembers(workspaceId, authentication)) {
      return serveJar();
    }

    throw new ResponseStatusException(
        HttpStatus.UNAUTHORIZED,
        "Provide a valid registration token or authenticate with the platform");
  }

  private ResponseEntity<Resource> serveJar() {
    Path jar = resolveAgentJar();
    return ResponseEntity.ok()
        .header("Content-Type", "application/java-archive")
        .header("Content-Disposition", "attachment; filename=" + jar.getFileName())
        .body(new FileSystemResource(jar));
  }

  /**
   * Locates the standalone agent jar. The docker image ships it in
   * /app/uop-agent-sdk/target; a local dev run finds it in the repo's
   * uop-agent-sdk/target. Overridable with -Dapp.dev.agent-jar.
   */
  private Path resolveAgentJar() {
    String configured = System.getProperty("app.dev.agent-jar");
    if (configured != null && !configured.isBlank()) {
      Path path = Paths.get(configured);
      if (Files.isRegularFile(path)) {
        return path.toAbsolutePath();
      }
    }

    String userDir = System.getProperty("user.dir");
    List<Path> directories = List.of(
        Paths.get("uop-agent-sdk", "target"),
        Paths.get("..", "uop-agent-sdk", "target"),
        Paths.get(userDir, "uop-agent-sdk", "target"),
        Paths.get(userDir, "..", "uop-agent-sdk", "target"),
        Paths.get("/app", "uop-agent-sdk", "target"));

    for (Path directory : directories) {
      if (!Files.isDirectory(directory)) {
        continue;
      }
      try (Stream<Path> files = Files.list(directory)) {
        var jar = files
            .filter(path -> path.getFileName().toString()
                .endsWith("-standalone.jar"))
            .filter(path -> !path.getFileName().toString()
                .contains("original"))
            .max(Comparator.comparing(path -> path.getFileName().toString()));
        if (jar.isPresent()) {
          return jar.get().toAbsolutePath();
        }
      } catch (IOException ignored) {
        // Try the next candidate directory.
      }
    }

    throw new ResponseStatusException(
        HttpStatus.NOT_FOUND,
        "Agent JAR not found on the server. Build it with: "
            + "./mvnw -pl uop-agent-sdk -am package -DskipTests -Pstandalone");
  }
}
