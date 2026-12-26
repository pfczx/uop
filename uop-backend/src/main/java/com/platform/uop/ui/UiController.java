package com.platform.uop.ui;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

@Profile("dev")
@Controller
public class UiController {

	@GetMapping("/ui")
	public String home() {
		return "ui/home";
	}

	@GetMapping("/ui/home")
	public String homeAlias() {
		return "ui/home";
	}

	@GetMapping("/ui/workspaces")
	public String workspaces() {
		return "ui/workspaces";
	}

	@GetMapping("/ui/monitors")
	public String monitors() {
		return "ui/monitors";
	}
}
