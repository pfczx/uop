package com.platform.uop.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "uop.frontend")
public record FrontendModeProperties(String mode) {

	public FrontendModeProperties {
		if (mode == null || mode.isBlank()) {
			mode = "lightweight";
		}
	}
}
