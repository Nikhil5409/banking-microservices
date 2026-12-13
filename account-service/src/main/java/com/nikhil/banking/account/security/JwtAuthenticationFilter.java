package com.nikhil.banking.account.security;

import io.jsonwebtoken.JwtException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;

/**
 * Defense in depth: the gateway already checked the token, but this service
 * checks it again rather than trusting the X-User-* headers alone. If someone
 * reaches the service directly (bypassing the gateway), forged headers get them
 * nothing. When the gateway's headers are present they must match the token.
 */
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    static final String USER_ID_HEADER = "X-User-Id";
    private static final String BEARER_PREFIX = "Bearer ";

    private final JwtValidator jwtValidator;

    public JwtAuthenticationFilter(JwtValidator jwtValidator) {
        this.jwtValidator = jwtValidator;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        // Internal endpoints are authenticated by the API key only.
        return request.getRequestURI().startsWith(InternalApiKeyFilter.INTERNAL_PATH_PREFIX);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {

        String authHeader = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (authHeader != null && authHeader.startsWith(BEARER_PREFIX)) {
            try {
                AuthenticatedUser user = jwtValidator.validate(authHeader.substring(BEARER_PREFIX.length()));
                if (headerMatchesToken(request.getHeader(USER_ID_HEADER), user)) {
                    var authentication = new UsernamePasswordAuthenticationToken(
                            user, null, List.of(new SimpleGrantedAuthority("ROLE_" + user.role())));
                    SecurityContextHolder.getContext().setAuthentication(authentication);
                }
            } catch (JwtException | IllegalArgumentException e) {
                // Leave the request unauthenticated; Spring Security answers 401.
            }
        }
        chain.doFilter(request, response);
    }

    private boolean headerMatchesToken(String userIdHeader, AuthenticatedUser user) {
        return userIdHeader == null || userIdHeader.equals(String.valueOf(user.userId()));
    }
}
