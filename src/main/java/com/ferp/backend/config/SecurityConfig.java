package com.ferp.backend.config;

import jakarta.servlet.DispatcherType;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.web.authentication.session.ChangeSessionIdAuthenticationStrategy;
import org.springframework.security.web.authentication.session.CompositeSessionAuthenticationStrategy;
import org.springframework.security.web.authentication.session.SessionAuthenticationStrategy;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CsrfAuthenticationStrategy;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.security.web.csrf.HttpSessionCsrfTokenRepository;
import org.springframework.security.web.authentication.logout.HttpStatusReturningLogoutSuccessHandler;
import org.springframework.security.core.session.SessionRegistry;
import org.springframework.security.core.session.SessionRegistryImpl;
import org.springframework.security.web.session.HttpSessionEventPublisher;
import org.springframework.security.web.authentication.session.RegisterSessionAuthenticationStrategy;
import org.springframework.security.web.session.ConcurrentSessionFilter;

import java.util.List;

@Configuration
public class SecurityConfig {

    @Bean
    public SecurityContextRepository securityContextRepository() {
        return new HttpSessionSecurityContextRepository();
    }

    @Bean
    public CsrfTokenRepository csrfTokenRepository() {
        return new HttpSessionCsrfTokenRepository();
    }

    @Bean
    public SessionAuthenticationStrategy sessionAuthenticationStrategy(
            CsrfTokenRepository csrfTokenRepository,
            SessionRegistry sessionRegistry) {

        return new CompositeSessionAuthenticationStrategy(
                List.of(
                        new ChangeSessionIdAuthenticationStrategy(),
                        new CsrfAuthenticationStrategy(csrfTokenRepository),
                        new RegisterSessionAuthenticationStrategy(sessionRegistry)
                )
        );
    }

    @Bean
    public SecurityFilterChain securityFilterChain(
            HttpSecurity http,
            SecurityContextRepository securityContextRepository,
            CsrfTokenRepository csrfTokenRepository,
            SessionRegistry sessionRegistry) throws Exception {

        http
                .authorizeHttpRequests(auth -> auth
                        .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/health").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/auth/csrf").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/auth/login").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/auth/me").authenticated()
                        .requestMatchers(HttpMethod.POST, "/api/auth/change-password").authenticated()
                        .requestMatchers(HttpMethod.GET, "/api/admin/staff").hasRole("SYSTEM_ADMIN")
                        .requestMatchers(HttpMethod.POST, "/api/admin/staff").hasRole("SYSTEM_ADMIN")
                        .requestMatchers(HttpMethod.PATCH, "/api/admin/staff/*/disable").hasRole("SYSTEM_ADMIN")
                        .requestMatchers(HttpMethod.PATCH, "/api/admin/staff/*/reactivate").hasRole("SYSTEM_ADMIN")
                        .requestMatchers(HttpMethod.POST, "/api/admin/staff/*/reset-password").hasRole("SYSTEM_ADMIN")
                        .requestMatchers(
                                HttpMethod.GET,
                                "/api/degree-programmes",
                                "/api/degree-programmes/*"
                        ).hasAnyRole("SENIOR_STAFF", "JUNIOR_STAFF")

                        .requestMatchers(
                                HttpMethod.POST,
                                "/api/degree-programmes"
                        ).hasRole("SENIOR_STAFF")

                        .requestMatchers(
                                HttpMethod.PUT,
                                "/api/degree-programmes/*"
                        ).hasRole("SENIOR_STAFF")

                        .requestMatchers(
                                HttpMethod.DELETE,
                                "/api/degree-programmes/*"
                        ).hasRole("SENIOR_STAFF")

                        .requestMatchers(
                                HttpMethod.GET,
                                "/api/course-modules",
                                "/api/course-modules/*"
                        ).hasAnyRole("SENIOR_STAFF", "JUNIOR_STAFF")

                        .requestMatchers(HttpMethod.POST, "/api/course-modules"
                        ).hasRole("SENIOR_STAFF")

                        .requestMatchers(HttpMethod.PUT, "/api/course-modules/*"
                        ).hasRole("SENIOR_STAFF")

                        .requestMatchers(HttpMethod.DELETE, "/api/course-modules/*"
                        ).hasRole("SENIOR_STAFF")

                        .requestMatchers(
                                HttpMethod.POST,
                                "/api/students/import/preview"
                        ).hasRole("JUNIOR_STAFF")

                        .requestMatchers(
                                HttpMethod.POST,
                                "/api/students/import/confirm"
                        ).hasRole("JUNIOR_STAFF")

                        .requestMatchers(
                                HttpMethod.POST,
                                "/api/students/import/confirm"
                        ).hasRole("JUNIOR_STAFF")

                        .requestMatchers(
                                HttpMethod.POST,
                                "/api/students"
                        ).hasRole("JUNIOR_STAFF")

                        .requestMatchers(
                                HttpMethod.PUT,
                                "/api/students/*"
                        ).hasRole("JUNIOR_STAFF")

                        .requestMatchers(
                                HttpMethod.PATCH,
                                "/api/students/*/fourth-year-display"
                        ).hasRole("JUNIOR_STAFF")

                        .requestMatchers(
                                HttpMethod.GET,
                                "/api/students",
                                "/api/students/*"
                        ).hasAnyRole("JUNIOR_STAFF", "SENIOR_STAFF")

                        .requestMatchers(HttpMethod.POST,
                                "/api/student-annual-registrations")
                        .hasRole("JUNIOR_STAFF")
                        .requestMatchers(HttpMethod.POST,
                                "/api/student-annual-registrations/*/add-drop")
                        .hasRole("JUNIOR_STAFF")
                        .requestMatchers(HttpMethod.PATCH,
                                "/api/student-annual-registrations/*/modules/*")
                        .hasRole("SENIOR_STAFF")
                        .requestMatchers(HttpMethod.DELETE,
                                "/api/student-annual-registrations/*/modules/*")
                        .hasRole("SENIOR_STAFF")
                        .requestMatchers(HttpMethod.GET,
                                "/api/student-annual-registrations",
                                "/api/student-annual-registrations/*")
                        .hasAnyRole("JUNIOR_STAFF", "SENIOR_STAFF")

                        .requestMatchers(HttpMethod.POST, "/api/repeat-medical-registrations")
                        .hasRole("JUNIOR_STAFF")
                        .requestMatchers(HttpMethod.GET,
                                "/api/repeat-medical-registrations",
                                "/api/repeat-medical-registrations/previous-attempts")
                        .hasAnyRole("JUNIOR_STAFF", "SENIOR_STAFF")

                        .requestMatchers(HttpMethod.POST, "/api/examination-attendance/sessions",
                                "/api/examination-attendance/sessions/*/complete")
                        .hasRole("JUNIOR_STAFF")
                        .requestMatchers(HttpMethod.PUT,
                                "/api/examination-attendance/sessions/*/attendance")
                        .hasRole("JUNIOR_STAFF")
                        .requestMatchers(HttpMethod.GET,
                                "/api/examination-attendance/sessions",
                                "/api/examination-attendance/sessions/*",
                                "/api/examination-attendance/sessions/*/candidates")
                        .hasAnyRole("JUNIOR_STAFF", "SENIOR_STAFF")

                        .requestMatchers(HttpMethod.GET,
                                "/api/examination-results/sessions/*/template")
                        .hasRole("JUNIOR_STAFF")
                        .requestMatchers(HttpMethod.POST,
                                "/api/examination-results/sessions/*/preview",
                                "/api/examination-results/sessions/*/validate",
                                "/api/examination-results/sessions/*/save")
                        .hasRole("JUNIOR_STAFF")

                        .requestMatchers(HttpMethod.GET,
                                "/api/examination-results/sessions/*/publication-preview")
                        .hasAnyRole("JUNIOR_STAFF", "SENIOR_STAFF")
                        .requestMatchers(HttpMethod.POST,
                                "/api/examination-results/sessions/*/publish")
                        .hasRole("SENIOR_STAFF")

                        .requestMatchers(HttpMethod.POST,
                                "/api/examination-results/sessions/*/marks-correction-preview")
                        .hasRole("SENIOR_STAFF")
                        .requestMatchers(HttpMethod.PATCH,
                                "/api/examination-results/sessions/*/marks-correction")
                        .hasRole("SENIOR_STAFF")

                        .requestMatchers(HttpMethod.GET,
                                "/api/examination-special-results/sessions/*/candidates")
                        .hasAnyRole("JUNIOR_STAFF", "SENIOR_STAFF")
                        .requestMatchers(HttpMethod.PUT,
                                "/api/examination-special-results/sessions/*/medical")
                        .hasRole("JUNIOR_STAFF")
                        .requestMatchers(HttpMethod.PUT,
                                "/api/examination-special-results/sessions/*/withheld")
                        .hasRole("SENIOR_STAFF")

                        .requestMatchers(HttpMethod.GET,
                                "/api/student/examination-results")
                        .hasRole("STUDENT")

                        .requestMatchers(HttpMethod.GET,
                                "/api/student/academic-summary")
                        .hasRole("STUDENT")

                        .anyRequest().denyAll()
                )
                .securityContext(context -> context
                        .securityContextRepository(securityContextRepository)
                )
                .csrf(csrf -> csrf
                        .csrfTokenRepository(csrfTokenRepository)
                )
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .logout(logout -> logout
                        .logoutUrl("/api/auth/logout")
                        .invalidateHttpSession(true)
                        .clearAuthentication(true)
                        .deleteCookies("JSESSIONID")
                        .logoutSuccessHandler(
                                new HttpStatusReturningLogoutSuccessHandler(
                                        HttpStatus.OK
                                )
                        )
                )
                .requestCache(AbstractHttpConfigurer::disable)
                .exceptionHandling(exception -> exception
                        .authenticationEntryPoint(
                                new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)
                        )
                );

        http.addFilterAt(
                new ConcurrentSessionFilter(
                        sessionRegistry,
                        event -> event.getResponse().setStatus(
                                HttpStatus.UNAUTHORIZED.value()
                        )
                ),
                ConcurrentSessionFilter.class
        );

        return http.build();
    }

    @Bean
    public SessionRegistry sessionRegistry() {
        return new SessionRegistryImpl();
    }

    @Bean
    public HttpSessionEventPublisher httpSessionEventPublisher() {
        return new HttpSessionEventPublisher();
    }
}
