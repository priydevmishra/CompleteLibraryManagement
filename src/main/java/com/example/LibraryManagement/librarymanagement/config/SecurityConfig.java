package com.example.LibraryManagement.librarymanagement.config;

import com.example.LibraryManagement.librarymanagement.JWT.JWTAuthenticationFilter;
import com.example.LibraryManagement.librarymanagement.JWT.PasswordChangeRequiredFilter;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.modelmapper.ModelMapper;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

import java.io.IOException;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity // without this, every @PreAuthorize("hasRole('ADMIN')") is silently ignored
public class SecurityConfig {

    private static final ObjectMapper ERROR_WRITER = new ObjectMapper();

    /** Public, read-only endpoints for the landing page (and for uptime pings). */
    private static final String[] PUBLIC_READ_ONLY = {
            "/api/v1/books/trending",
            "/api/v1/books/recent",
            "/api/v1/categories/top"
    };

    private final JWTAuthenticationFilter jwtAuthenticationFilter;

    public SecurityConfig(JWTAuthenticationFilter jwtAuthenticationFilter){
        this.jwtAuthenticationFilter = jwtAuthenticationFilter;
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity httpSecurity) throws Exception {
        httpSecurity
                .csrf(AbstractHttpConfigurer::disable)
                // uses the CorsConfigurationSource bean from CORSConfig (allowed frontend origins)
                .cors(Customizer.withDefaults())
                .authorizeHttpRequests((request)->{
                    request
                            // login and logout (there is no public sign-up)
                            .requestMatchers("/api/v1/auth/**").permitAll()
                            // public landing-page data (read only). HEAD too: uptime monitors such as
                            // UptimeRobot check with HEAD, and a 401 there would report the API as down
                            .requestMatchers(HttpMethod.GET, PUBLIC_READ_ONLY).permitAll()
                            .requestMatchers(HttpMethod.HEAD, PUBLIC_READ_ONLY).permitAll()
                            .requestMatchers("/swagger-ui/**", "/v3/api-docs/**").permitAll()
                            // second safety net on top of @PreAuthorize in AdminController
                            .requestMatchers("/api/v1/admins/**").hasRole("ADMIN")
                            // sends real SMS from the gateway phone -> admins only (also checked in SmsController)
                            .requestMatchers("/api/sms/**").hasRole("ADMIN")
                            .anyRequest().authenticated();
                })
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .sessionManagement(session-> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .exceptionHandling(ex -> ex
                        // no / invalid / expired / revoked token -> 401 JSON (instead of an empty 403)
                        .authenticationEntryPoint((req, res, e) ->
                                writeError(req, res, HttpStatus.UNAUTHORIZED, "Authentication required"))
                        // logged in but not allowed (e.g. USER calling an ADMIN url) -> 403 JSON
                        .accessDeniedHandler((req, res, e) ->
                                writeError(req, res, HttpStatus.FORBIDDEN, "You do not have permission to perform this action")))
                .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class)
                // temporary-password users may only change their password (see the filter)
                .addFilterAfter(new PasswordChangeRequiredFilter(), JWTAuthenticationFilter.class);
        return httpSecurity.build();
    }

    private static void writeError(HttpServletRequest request, HttpServletResponse response,
                                   HttpStatus status, String message) throws IOException {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("timestamp", LocalDateTime.now().toString());
        body.put("status", status.value());
        body.put("error", status.getReasonPhrase());
        body.put("message", message);
        body.put("path", request.getRequestURI());

        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        ERROR_WRITER.writeValue(response.getOutputStream(), body);
    }

    @Bean
    public PasswordEncoder passwordEncoder(){
        return new BCryptPasswordEncoder();
    }

    @Bean
    public AuthenticationManager authenticationManager(AuthenticationConfiguration config) throws Exception {
        return config.getAuthenticationManager();
    }

    @Bean
    public ModelMapper modelMapper() {
        return new ModelMapper();
    }
}
