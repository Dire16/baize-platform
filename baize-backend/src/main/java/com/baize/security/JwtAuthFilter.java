package com.baize.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;

@Slf4j
@Component
@RequiredArgsConstructor
public class JwtAuthFilter extends OncePerRequestFilter {

    private final JwtTokenService jwtTokenService;
    private final UserOrgRepository userOrgRepository;

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {
        try {
            String authHeader = request.getHeader(HttpHeaders.AUTHORIZATION);
            if (authHeader != null && authHeader.startsWith("Bearer ")) {
                String token = authHeader.substring(7).trim();
                try {
                    String userCode = jwtTokenService.parseUserCode(token);
                    userOrgRepository.findByUserCode(userCode).ifPresent(ctx -> {
                        UserContextHolder.set(ctx);
                        List<SimpleGrantedAuthority> authorities = (ctx.getRoleCodes() != null && !ctx.getRoleCodes().isEmpty())
                                ? ctx.getRoleCodes().stream().map(r -> new SimpleGrantedAuthority("ROLE_" + r)).toList()
                                : List.of(new SimpleGrantedAuthority("ROLE_" + ctx.getRoleCode()));
                        UsernamePasswordAuthenticationToken auth = new UsernamePasswordAuthenticationToken(
                                ctx.getUserCode(),
                                null,
                                authorities
                        );
                        SecurityContextHolder.getContext().setAuthentication(auth);
                    });
                } catch (Exception ex) {
                    log.debug("[JwtAuthFilter] Invalid or expired token: {}", ex.getMessage());
                }
            }
            filterChain.doFilter(request, response);
        } finally {
            UserContextHolder.clear();
        }
    }
}
