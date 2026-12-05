package com.example.LibraryManagement.librarymanagement.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.Arrays;
import java.util.List;

/**
 * Which browser origins may call the API from another domain (for example the frontend on Vercel).
 * Set CORS_ALLOWED_ORIGINS to a comma-separated list, e.g. {@code https://my-library.vercel.app}.
 * Patterns such as {@code https://my-library-*.vercel.app} work too. Spring Security uses this
 * bean through {@code cors(...)} in {@link SecurityConfig}, so preflight requests are answered
 * before authentication.
 */
@Configuration
public class CORSConfig {

    @Bean
    public CorsConfigurationSource corsConfigurationSource(
            @Value("${library.cors.allowed-origins}") String allowedOrigins) {
        CorsConfiguration config = new CorsConfiguration();
        config.setAllowedOriginPatterns(parseOrigins(allowedOrigins));
        config.setAllowedMethods(List.of("GET", "POST", "PUT", "DELETE", "PATCH", "OPTIONS"));
        config.setAllowedHeaders(List.of("*"));
        config.setAllowCredentials(true);
        config.setMaxAge(3600L);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", config);
        return source;
    }

    /** "a, b/ ,," -> [a, b] (trailing slashes removed: a browser's Origin header never has one) */
    static List<String> parseOrigins(String value) {
        return Arrays.stream(value.split(","))
                .map(String::trim)
                .map(o -> o.endsWith("/") ? o.substring(0, o.length() - 1) : o)
                .filter(o -> !o.isEmpty())
                .toList();
    }
}
