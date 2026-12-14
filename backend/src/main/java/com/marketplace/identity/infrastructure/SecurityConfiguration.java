package com.marketplace.identity.infrastructure;

import com.marketplace.platform.domain.DomainError;
import com.marketplace.platform.domain.ErrorCode;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

/**
 * Stateless API security (ADR-004).
 */
@Configuration
public class SecurityConfiguration {

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new Argon2PasswordEncoder(16, 32, 4, 65536, 3);
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http, JwtAuthenticationFilter jwt,
            OriginCheckFilter originCheck, ProblemWriter problems) throws Exception {
        http
                .csrf(csrf -> csrf.disable())
                .formLogin(form -> form.disable())
                .httpBasic(basic -> basic.disable())
                .logout(logout -> logout.disable())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(HttpMethod.GET, "/api/v1/health", "/actuator/**").permitAll()
                        .requestMatchers("/api/v1/auth/**").permitAll()
                        .requestMatchers("/api/v1/admin/**").hasRole("ADMIN")
                        .requestMatchers("/api/v1/me/**").authenticated()
                        .requestMatchers(HttpMethod.POST, "/api/v1/listings/**").authenticated()
                        .requestMatchers(HttpMethod.PUT, "/api/v1/listings/**").authenticated()
                        .requestMatchers(HttpMethod.PATCH, "/api/v1/listings/**").authenticated()
                        .requestMatchers(HttpMethod.DELETE, "/api/v1/listings/**").authenticated()
                        .requestMatchers(HttpMethod.POST, "/api/v1/comments/**").authenticated()
                        .requestMatchers(HttpMethod.PATCH, "/api/v1/comments/**").authenticated()
                        .requestMatchers(HttpMethod.DELETE, "/api/v1/comments/**").authenticated()
                        .requestMatchers(HttpMethod.POST, "/api/v1/media/**").authenticated()
                        .requestMatchers(HttpMethod.DELETE, "/api/v1/media/**").authenticated()
                        .requestMatchers("/api/v1/orders/**", "/api/v1/inquiries/**", "/api/v1/bids/**",
                                "/api/v1/payments/**", "/api/v1/privacy/**", "/api/v1/reports/**",
                                "/api/v1/notifications/**", "/api/v1/moderation/**").authenticated()
                        // Unknown API paths stay anonymous so the error model can return 404;
                        // sensitive namespaces are enumerated above rather than relying on anyRequest.
                        .anyRequest().permitAll())
                .exceptionHandling(exceptions -> exceptions
                        .authenticationEntryPoint((request, response, ex) ->
                                problems.write(request, response, DomainError.of(
                                        ErrorCode.MARKETPLACE_UNAUTHENTICATED,
                                        "Access token is missing or invalid")))
                        .accessDeniedHandler((request, response, ex) ->
                                problems.write(request, response, DomainError.of(
                                        ErrorCode.MARKETPLACE_FORBIDDEN,
                                        "Access is denied"))))
                .addFilterBefore(originCheck, UsernamePasswordAuthenticationFilter.class)
                .addFilterBefore(jwt, UsernamePasswordAuthenticationFilter.class);
        return http.build();
    }
}
