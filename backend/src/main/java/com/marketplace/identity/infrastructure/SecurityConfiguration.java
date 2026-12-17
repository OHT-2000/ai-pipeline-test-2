package com.marketplace.identity.infrastructure;

import com.marketplace.platform.domain.DomainError;
import com.marketplace.platform.domain.ErrorCode;
import org.springframework.context.annotation.Bean;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

/**
 * Stateless API security (ADR-004).
 */
@Configuration
@EnableMethodSecurity
public class SecurityConfiguration {

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new Argon2PasswordEncoder(16, 32, 4, 65536, 3);
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http, JwtAuthenticationFilter jwt,
            OriginCheckFilter originCheck, ProblemWriter problems,
            @Qualifier("requestMappingHandlerMapping") RequestMappingHandlerMapping handlerMapping)
            throws Exception {
        http
                .csrf(csrf -> csrf.disable())
                .formLogin(form -> form.disable())
                .httpBasic(basic -> basic.disable())
                .logout(logout -> logout.disable())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/api/v1/health", "/actuator/**").permitAll()
                        .requestMatchers("/api/v1/auth/**").permitAll()
                        .requestMatchers("/api/v1/categories").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/v1/catalog/**").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/v1/media/*/content").permitAll()
                        .requestMatchers("/api/v1/banners/**").permitAll()
                        .requestMatchers("/api/v1/admin/**").hasRole("ADMIN")
                        .requestMatchers("/api/v1/moderation/**").hasAnyRole("MODERATOR", "ADMIN")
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
                                "/api/v1/notifications/**").authenticated()
                        // Known API paths default to authenticated; unknown paths stay anonymous so
                        // the error model can return 404 instead of 401.
                        .requestMatchers("/api/v1/**").access((authentication, context) -> {
                            try {
                                if (handlerMapping.getHandler(context.getRequest()) == null) {
                                    return new AuthorizationDecision(true);
                                }
                            } catch (Exception ex) {
                                return new AuthorizationDecision(false);
                            }
                            var current = authentication.get();
                            return new AuthorizationDecision(current != null && current.isAuthenticated());
                        })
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
