package com.platform.uop.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class FrontendModePropertiesTest {

	@Test
	void nullModeDefaultsToLightweight() {
		FrontendModeProperties props = new FrontendModeProperties(null);
		assertThat(props.mode()).isEqualTo("lightweight");
	}

	@Test
	void blankModeDefaultsToLightweight() {
		FrontendModeProperties props = new FrontendModeProperties("  ");
		assertThat(props.mode()).isEqualTo("lightweight");
	}

	@Test
	void readsMode() {
		FrontendModeProperties props = new FrontendModeProperties("full");
		assertThat(props.mode()).isEqualTo("full");
	}
}
