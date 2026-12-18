package com.platform.uop.agent;

import com.platform.uop.agent.sdk.AgentSession;
import com.platform.uop.agent.sdk.Collector;
import com.platform.uop.agent.sdk.CredentialStore;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.type.filter.AnnotationTypeFilter;

import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;

import org.springframework.core.type.filter.AnnotationTypeFilter;
import picocli.CommandLine;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;

@Command(name = "uop-agent", mixinStandardHelpOptions = true, version = "0.1.0",
    description = "UOP Universal Monitoring Agent")
public class AgentLauncher implements Callable<Integer> {

  @Option(names = {"-p", "--platform"}, description = "Platform gRPC address (host:port)", required = true)
  String platformUrl;

  @Option(names = {"-t", "--token"}, description = "Registration token (required for first run)")
  String registrationToken;

  @Option(names = {"-c", "--config"}, description = "Path to YAML config file")
  Path configFile;

  @Option(names = {"-v", "--verbose"}, description = "Enable debug logging")
  boolean verbose;

  @Option(names = {"--cred-path"}, description = "Path to credential store")
  Path credentialPath;

  public static void main(String[] args) {
    int exitCode = new CommandLine(new AgentLauncher()).execute(args);
    System.exit(exitCode);
  }

  @Override
  public Integer call() throws Exception {
    if (verbose) {
      System.setProperty("log.level", "DEBUG");
    }

    String[] parts = platformUrl.split(":");
    String host = parts[0];
    int port = parts.length > 1 ? Integer.parseInt(parts[1]) : 9090;

    Path credPath = credentialPath != null
        ? credentialPath
        : Paths.get(System.getProperty("user.home"), ".uop-agent", "credentials");

    // 1. Discover ALL collectors on classpath (Spring @Component scan)
    List<Collector> allCollectors = discoverCollectors();

    // 2. Connect to platform and get initial descriptor
    CredentialStore credentialStore = new CredentialStore(credPath);
    AgentSession agentSession = new AgentSession(
        host, port, registrationToken, 
        allCollectors, credentialStore);

    // Start the agent - it will connect, get descriptor, validate, and activate needed collectors
    agentSession.start();
    agentSession.awaitTermination();

    return 0;
  }

  private static List<Collector> discoverCollectors() {
    // Scan for @Component classes implementing Collector in both built-in and custom packages
    ClassPathScanningCandidateComponentProvider scanner = 
        new ClassPathScanningCandidateComponentProvider(false);
    scanner.addIncludeFilter(new AnnotationTypeFilter(org.springframework.stereotype.Component.class));
    
    Set<org.springframework.beans.factory.config.BeanDefinition> beans = new java.util.LinkedHashSet<>();
    beans.addAll(scanner.findCandidateComponents("com.platform.uop.collectors"));
    beans.addAll(scanner.findCandidateComponents("com.custom.collectors"));
    
    List<Collector> collectors = new ArrayList<>();
    for (var beanDef : beans) {
      try {
        Class<?> clazz = Class.forName(beanDef.getBeanClassName());
        if (Collector.class.isAssignableFrom(clazz)) {
          Collector collector = (Collector) clazz.getDeclaredConstructor().newInstance();
          collectors.add(collector);
        }
      } catch (Exception e) {
        System.err.println("Failed to instantiate collector: " + beanDef.getBeanClassName());
        e.printStackTrace();
      }
    }
    
    return collectors;
  }
}