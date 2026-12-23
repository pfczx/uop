package com.platform.uop.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.ViewControllerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Profile("dev")
@Configuration
public class FrontendModeConfig implements WebMvcConfigurer {

	private final FrontendModeProperties frontendMode;

	public FrontendModeConfig(FrontendModeProperties frontendMode) {
		this.frontendMode = frontendMode;
	}

	@Override
	public void addViewControllers(ViewControllerRegistry registry) {
		String root = frontendMode.mode().equals("lightweight") ? "/ui" : "/app";
		registry.addRedirectViewController("/", root);
	}

	@Override
	public void addResourceHandlers(ResourceHandlerRegistry registry) {
		registry.addResourceHandler("/webjars/**")
			.addResourceLocations("classpath:/META-INF/resources/webjars/");
	}
}
