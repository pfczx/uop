package com.platform.uop.auth.config;

import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

import com.platform.uop.auth.security.UserDetailsServiceImpl;

import lombok.RequiredArgsConstructor;

@Configuration
@EnableMethodSecurity
@RequiredArgsConstructor
public class SecurityConfig {

  private final UserDetailsServiceImpl userDetailsService;
  private final PasswordEncoder passwordEncoder;
  private final UserStatusFilter userStatusFilter;

  @Value("${app.security.csrf-enabled:true}")
  private boolean csrfEnabled;

  @Bean
  public SecurityFilterChain securityFilterChain(HttpSecurity http, Environment env) throws Exception {

    if (!csrfEnabled) {
      http.csrf(csrf -> csrf.disable());
    } else {
      // Login and setup are unauthenticated JSON POSTs; CSRF protection
      // would reject them before they reach the controllers. For the other
      // state-changing endpoints the token is stored in a readable cookie
      // so the browser frontends (Thymeleaf+HTMX now, React later) can send
      // it back with the X-XSRF-TOKEN header.
      http.csrf(csrf -> csrf
          .csrfTokenRepository(
              org.springframework.security.web.csrf.CookieCsrfTokenRepository
                  .withHttpOnlyFalse())
          .ignoringRequestMatchers(
              "/api/auth/login", "/api/auth/logout", "/api/setup/**"));
    }

    boolean dev = env.acceptsProfiles(Profiles.of("dev"));

    http
        .formLogin(form -> form.disable())
        .securityContext(context -> context.requireExplicitSave(false))
        .httpBasic(httpBasic -> httpBasic.disable())
        .exceptionHandling(exceptions -> exceptions
            .authenticationEntryPoint((request, response, authException) -> {
              response.sendError(HttpServletResponse.SC_UNAUTHORIZED, "Unauthorized");
            }))
        .authorizeHttpRequests(auth -> {
            auth.requestMatchers("/api/setup/**").permitAll()
                .requestMatchers("/api/auth/login", "/api/auth/logout").permitAll()
                .requestMatchers("/api/users").permitAll()
                .requestMatchers("/swagger-ui/**", "/v3/api-docs/**", "/swagger-ui.html").permitAll()
                .requestMatchers("/actuator/**").permitAll()
                // Lightweight frontend: pages render for everyone; the data
                // endpoints behind them still require authentication and
                // the pages show a login form until /api/auth/me succeeds.
                .requestMatchers("/ui/**", "/ui/styles.css", "/ui/theme.js").permitAll()
                .requestMatchers("/webjars/**").permitAll()
                .requestMatchers("/install-agent.sh").permitAll()
                .requestMatchers("/uninstall-agent.sh").permitAll()
                // Agent jar download: the controller authenticates via a
                // registration token (fresh machine onboarding) or a
                // manager session itself.
                .requestMatchers("/api/v1/workspaces/*/monitors/*/agent/jar").permitAll()
                .requestMatchers("/favicon.ico", "/css/**", "/js/**", "/images/**").permitAll();
            if (dev) {
                auth.requestMatchers("/api/dev/**").permitAll()
                    .requestMatchers("/playground.html").permitAll();
            } else {
                auth.requestMatchers("/playground.html").denyAll();
            }
            auth.requestMatchers("/api/admin/**").hasRole("ADMIN")
                .requestMatchers("/api/users/**").authenticated()
                .anyRequest().authenticated();
        })
        .addFilterAfter(userStatusFilter, UsernamePasswordAuthenticationFilter.class);

    return http.build();
  }

  @Bean
  public DaoAuthenticationProvider authenticationProvider() {
    DaoAuthenticationProvider provider = new DaoAuthenticationProvider(userDetailsService);
    provider.setPasswordEncoder(passwordEncoder);
    return provider;

  }

  @Bean
  public AuthenticationManager authenticationManager(
      AuthenticationConfiguration configuration) throws Exception {

    return configuration.getAuthenticationManager();
  }

  @Bean
  public SecurityContextRepository securityContextRepository() {
    return new HttpSessionSecurityContextRepository();
  }

}
