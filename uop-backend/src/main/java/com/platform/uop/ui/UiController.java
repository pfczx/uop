package com.platform.uop.ui;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * Lightweight frontend routes. Available in every profile: the pages render
 * for everyone, the data APIs behind them enforce authentication, and the
 * pages fall back to a login screen when there is no session.
 */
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

	@GetMapping("/ui/monitor")
	public String monitor() {
		return "ui/monitor";
	}

	@GetMapping("/ui/users")
	public String users() {
		return "ui/users";
	}

	@GetMapping("/ui/account")
	public String account() {
		return "ui/account";
	}
}
