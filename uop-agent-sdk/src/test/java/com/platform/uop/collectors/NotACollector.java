package com.platform.uop.collectors;

import org.springframework.stereotype.Component;

/**
 * Test class that is a Spring component but does not implement Collector;
 * AgentLauncher must ignore it.
 */
@Component
public class NotACollector {
}
