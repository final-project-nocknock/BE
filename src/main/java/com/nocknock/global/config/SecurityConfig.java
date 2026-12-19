package com.nocknock.global.config;

import com.nocknock.domain.auth.service.AuthTokenService;
import com.nocknock.global.exception.GlobalErrorCode;
import com.nocknock.security.filter.BearerAuthenticationFilter;
import com.nocknock.security.handler.SecurityResponseWriter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.crypto.password.Pbkdf2PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import tools.jackson.databind.ObjectMapper;

@Configuration
public class SecurityConfig {

    @Bean
    public PasswordEncoder passwordEncoder() {
        return Pbkdf2PasswordEncoder.defaultsForSpringSecurity_v5_8();
    }

    @Bean
    public SecurityResponseWriter securityResponseWriter(ObjectMapper objectMapper) {
        return new SecurityResponseWriter(objectMapper);
    }

    @Bean
    public SecurityFilterChain securityFilterChain(
            HttpSecurity http,
            Environment environment,
            AuthTokenService authTokenService,
            SecurityResponseWriter responseWriter
    ) throws Exception {
        http
                .cors(Customizer.withDefaults())
                .csrf(csrf -> csrf
                        .ignoringRequestMatchers("/api/v1/auth/signup"))
                .sessionManagement(session -> session
                        .sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(authorize -> {
                    authorize.requestMatchers(
                            HttpMethod.POST,
                            "/api/v1/auth/signup"
                    ).permitAll();

                    if (environment.acceptsProfiles(Profiles.of("dev"))) {
                        authorize.requestMatchers(
                                "/swagger-ui.html",
                                "/swagger-ui/**",
                                "/v3/api-docs/**",
                                "/v3/api-docs.yaml"
                        ).permitAll();
                    }

                    authorize.anyRequest().authenticated();
                })
                .exceptionHandling(exception -> exception
                        .authenticationEntryPoint((request, response, error) ->
                                responseWriter.writeErrorResponse(
                                        response,
                                        GlobalErrorCode.UNAUTHORIZED
                                ))
                        .accessDeniedHandler((request, response, error) ->
                                responseWriter.writeErrorResponse(
                                        response,
                                        GlobalErrorCode.FORBIDDEN
                                )))
                .addFilterBefore(
                        new BearerAuthenticationFilter(authTokenService, responseWriter),
                        UsernamePasswordAuthenticationFilter.class
                );

        return http.build();
    }

}