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
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.OrRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;
import tools.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.List;

@Configuration
public class SecurityConfig {

    @Bean
    public PasswordEncoder passwordEncoder() {
        return Pbkdf2PasswordEncoder
                .defaultsForSpringSecurity_v5_8();
    }

    @Bean
    public SecurityResponseWriter securityResponseWriter(
            ObjectMapper objectMapper
    ) {
        return new SecurityResponseWriter(
                objectMapper
        );
    }

    private RequestMatcher createPublicEndpoints(
            Environment environment
    ) {
        var paths = PathPatternRequestMatcher.withDefaults();

        List<RequestMatcher> matchers = new ArrayList<>();

        matchers.add(
                paths.matcher(
                        HttpMethod.POST,
                        "/api/v1/auth/signup"
                )
        );

        matchers.add(
                paths.matcher(
                        HttpMethod.POST,
                        "/api/v1/auth/login"
                )
        );

        matchers.add(
                paths.matcher(HttpMethod.GET, "/api/v1/health/live")
        );

        matchers.add(
                paths.matcher(HttpMethod.GET, "/api/v1/health/ready")
        );

        if (environment.acceptsProfiles(
                Profiles.of("dev")
        )) {
            matchers.add(paths.matcher("/swagger-ui.html"));
            matchers.add(paths.matcher("/swagger-ui/**"));
            matchers.add(paths.matcher("/v3/api-docs"));
            matchers.add(paths.matcher("/v3/api-docs/**"));
            matchers.add(paths.matcher("/v3/api-docs.yaml"));
        }

        return new OrRequestMatcher(matchers);
    }

    @Bean
    public SecurityFilterChain securityFilterChain(
            HttpSecurity http,
            Environment environment,
            AuthTokenService authTokenService,
            SecurityResponseWriter responseWriter
    ) throws Exception {
        RequestMatcher publicEndpoints =
                createPublicEndpoints(environment);

        var paths = PathPatternRequestMatcher.withDefaults();

        http
                .cors(Customizer.withDefaults())
                .csrf(csrf -> csrf
                        .ignoringRequestMatchers(
                                "/api/v1/auth/signup",
                                "/api/v1/auth/login",
                                "/api/v1/auth/logout"
                        )
                        .ignoringRequestMatchers(
                                paths.matcher(
                                        HttpMethod.POST,
                                        "/api/v1/needs/classify"
                                ),
                                paths.matcher(
                                        HttpMethod.POST,
                                        "/api/v1/needs"
                                ),
                                paths.matcher(
                                        HttpMethod.PATCH,
                                        "/api/v1/needs/{needId}"
                                ),
                                paths.matcher(
                                        HttpMethod.POST,
                                        "/api/v1/needs/{needId}/reviews"
                                ),
                                paths.matcher(
                                        HttpMethod.POST,
                                        "/api/v1/knocks/{knockId}/admit"
                                ),
                                paths.matcher(
                                        HttpMethod.POST,
                                        "/api/v1/knocks/{knockId}/return"
                                ),
                                paths.matcher(
                                        HttpMethod.PATCH,
                                        "/api/v1/users/me/onboarding"
                                ),
                                paths.matcher(
                                        HttpMethod.PUT,
                                        "/api/v1/criteria/{categoryId}"
                                )
                        ))
                .sessionManagement(session -> session
                        .sessionCreationPolicy(
                                SessionCreationPolicy.STATELESS
                        ))
                .authorizeHttpRequests(authorize -> authorize
                        .requestMatchers(publicEndpoints)
                        .permitAll()
                        .anyRequest()
                        .authenticated()
                )
                .exceptionHandling(exception -> exception
                        .authenticationEntryPoint(
                                (request, response, error) ->
                                        responseWriter.writeErrorResponse(
                                                response,
                                                GlobalErrorCode.UNAUTHORIZED
                                        )
                        )
                        .accessDeniedHandler(
                                (request, response, error) ->
                                        responseWriter.writeErrorResponse(
                                                response,
                                                GlobalErrorCode.FORBIDDEN
                                        )
                        ))
                .addFilterBefore(
                        new BearerAuthenticationFilter(
                                authTokenService,
                                responseWriter,
                                publicEndpoints
                        ),
                        UsernamePasswordAuthenticationFilter.class
                );

        return http.build();
    }
}