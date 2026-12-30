package com.platform.uop.ui;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Method;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.GetMapping;

class UiControllerTest {

  private final UiController controller = new UiController();

  @Test
  @DisplayName("Should return ui/home view for GET /ui")
  void home() {
    assertThat(controller.home()).isEqualTo("ui/home");
  }

  @Test
  @DisplayName("Should return ui/home view for GET /ui/home")
  void homeAlias() {
    assertThat(controller.homeAlias()).isEqualTo("ui/home");
  }

  @Test
  @DisplayName("Should return ui/workspaces view for GET /ui/workspaces")
  void workspaces() {
    assertThat(controller.workspaces()).isEqualTo("ui/workspaces");
  }

  @Test
  @DisplayName("Should return ui/monitors view for GET /ui/monitors")
  void monitors() {
    assertThat(controller.monitors()).isEqualTo("ui/monitors");
  }

  @Test
  @DisplayName("Should return ui/monitor view for GET /ui/monitor")
  void monitor() {
    assertThat(controller.monitor()).isEqualTo("ui/monitor");
  }

  @Test
  @DisplayName("Should return ui/users view for GET /ui/users")
  void users() {
    assertThat(controller.users()).isEqualTo("ui/users");
  }

  @Test
  @DisplayName("Should return ui/account view for GET /ui/account")
  void account() {
    assertThat(controller.account()).isEqualTo("ui/account");
  }

  @Test
  @DisplayName("Should map home to GET /ui")
  void homeMapping() throws Exception {
    assertThat(mappingPath("home")).isEqualTo("/ui");
  }

  @Test
  @DisplayName("Should map workspaces to GET /ui/workspaces")
  void workspacesMapping() throws Exception {
    assertThat(mappingPath("workspaces")).isEqualTo("/ui/workspaces");
  }

  @Test
  @DisplayName("Should map monitors to GET /ui/monitors")
  void monitorsMapping() throws Exception {
    assertThat(mappingPath("monitors")).isEqualTo("/ui/monitors");
  }

  @Test
  @DisplayName("Should map monitor details to GET /ui/monitor")
  void monitorMapping() throws Exception {
    assertThat(mappingPath("monitor")).isEqualTo("/ui/monitor");
  }

  @Test
  @DisplayName("Should be available in every profile (no @Profile restriction)")
  void profile() {
    Profile profile = UiController.class.getAnnotation(Profile.class);
    assertThat(profile)
        .as("the lightweight frontend must not be dev-only")
        .isNull();
  }

  private String mappingPath(String methodName) throws Exception {
    Method method = UiController.class.getMethod(methodName);
    GetMapping mapping = method.getAnnotation(GetMapping.class);
    assertThat(mapping).isNotNull();
    assertThat(mapping.value()).hasSize(1);
    return mapping.value()[0];
  }
}
