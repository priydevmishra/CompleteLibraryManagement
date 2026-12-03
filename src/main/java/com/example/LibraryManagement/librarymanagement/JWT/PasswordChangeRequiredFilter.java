package com.example.LibraryManagement.librarymanagement.JWT;

import com.example.LibraryManagement.librarymanagement.Entity.User;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * A user with a temporary password (created by the librarian) may only:
 *   - see their profile          GET  /api/v1/users/me
 *   - set their own password     PUT  /api/v1/users/me/password
 *   - log out                    POST /api/v1/auth/logout
 * Everything else answers 403 with code PASSWORD_CHANGE_REQUIRED, so the frontend shows the popup.
 *
 * Not a @Component on purpose: it is added only inside the security chain (see SecurityConfig).
 */
public class PasswordChangeRequiredFilter extends OncePerRequestFilter {

    public static final String CODE = "PASSWORD_CHANGE_REQUIRED";
    private static final ObjectMapper JSON = new ObjectMapper();

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {

        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof User user
                && user.isMustChangePassword() && !isAllowed(request)) {
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("timestamp", LocalDateTime.now().toString());
            body.put("status", HttpStatus.FORBIDDEN.value());
            body.put("error", HttpStatus.FORBIDDEN.getReasonPhrase());
            body.put("code", CODE);
            body.put("message", "Please change your temporary password before using the library.");
            body.put("path", request.getRequestURI());
            response.setStatus(HttpStatus.FORBIDDEN.value());
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            JSON.writeValue(response.getOutputStream(), body);
            return;
        }
        chain.doFilter(request, response);
    }

    private static boolean isAllowed(HttpServletRequest request) {
        String method = request.getMethod();
        String path = request.getRequestURI().substring(request.getContextPath().length());
        return "OPTIONS".equals(method)
                || ("GET".equals(method) && "/api/v1/users/me".equals(path))
                || ("PUT".equals(method) && "/api/v1/users/me/password".equals(path))
                || ("POST".equals(method) && "/api/v1/auth/logout".equals(path));
    }
}
