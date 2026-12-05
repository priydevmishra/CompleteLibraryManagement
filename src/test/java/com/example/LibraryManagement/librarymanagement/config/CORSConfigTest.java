package com.example.LibraryManagement.librarymanagement.config;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.cors.CorsConfiguration;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class CORSConfigTest {

    @Test
    void parsesCommaSeparatedOriginsAndDropsTrailingSlashes() {
        assertThat(CORSConfig.parseOrigins(" https://my-library.vercel.app/ , http://localhost:5173,, "))
                .containsExactly("https://my-library.vercel.app", "http://localhost:5173");
    }

    @Test
    void vercelOriginAndPatternsAreAllowedOthersAreNot() {
        CorsConfiguration config = new CORSConfig()
                .corsConfigurationSource("https://my-library.vercel.app, https://my-library-*.vercel.app")
                .getCorsConfiguration(new MockHttpServletRequest("GET", "/api/v1/books"));

        assertThat(config).isNotNull();
        assertThat(config.checkOrigin("https://my-library.vercel.app")).isEqualTo("https://my-library.vercel.app");
        assertThat(config.checkOrigin("https://my-library-git-main-me.vercel.app")).isNotNull();
        assertThat(config.checkOrigin("https://someone-else.vercel.app")).isNull();
        assertThat(config.getAllowedMethods()).containsAll(List.of("GET", "POST", "PUT", "DELETE", "PATCH"));
    }
}
