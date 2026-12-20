package com.nocknock.security.filter;

import com.nocknock.domain.auth.service.AuthTokenService;
import com.nocknock.global.exception.CustomException;
import com.nocknock.global.exception.GlobalErrorCode;
import com.nocknock.security.handler.SecurityResponseWriter;
import com.nocknock.security.principal.AuthenticatedUser;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Collections;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@RequiredArgsConstructor
public class BearerAuthenticationFilter extends OncePerRequestFilter {

    private static final Pattern BEARER_PATTERN =
            Pattern.compile("(?i:Bearer) +([A-Za-z0-9_-]{43})");

    private final AuthTokenService authTokenService;
    private final SecurityResponseWriter responseWriter;
    private final RequestMatcher publicEndpoints;

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return publicEndpoints.matches(request);
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {
        List<String> headers = Collections.list(
                request.getHeaders(HttpHeaders.AUTHORIZATION)
        );

        if (headers.isEmpty()) {
            filterChain.doFilter(request, response);
            return;
        }

        if (headers.size() != 1) {
            SecurityContextHolder.clearContext();
            responseWriter.writeErrorResponse(
                    response,
                    GlobalErrorCode.UNAUTHORIZED
            );
            return;
        }

        Matcher matcher = BEARER_PATTERN.matcher(headers.getFirst());

        if (!matcher.matches()) {
            SecurityContextHolder.clearContext();
            responseWriter.writeErrorResponse(
                    response,
                    GlobalErrorCode.UNAUTHORIZED
            );
            return;
        }

        try {
            Long userId = authTokenService.getUserIdByToken(matcher.group(1));
            var principal = new AuthenticatedUser(userId);

            var authentication =
                    UsernamePasswordAuthenticationToken.authenticated(
                            principal,
                            null,
                            List.of()
                    );

            var context = SecurityContextHolder.createEmptyContext();
            context.setAuthentication(authentication);
            SecurityContextHolder.setContext(context);
        } catch (CustomException e) {
            SecurityContextHolder.clearContext();

            responseWriter.writeErrorResponse(
                    response,
                    e.getErrorCode() == GlobalErrorCode.UNAUTHORIZED
                            ? GlobalErrorCode.UNAUTHORIZED
                            : GlobalErrorCode.INTERNAL_SERVER_ERROR
            );
            return;
        } catch (RuntimeException e) {
            SecurityContextHolder.clearContext();

            responseWriter.writeErrorResponse(
                    response,
                    GlobalErrorCode.INTERNAL_SERVER_ERROR
            );
            return;
        }

        filterChain.doFilter(request, response);
    }
}