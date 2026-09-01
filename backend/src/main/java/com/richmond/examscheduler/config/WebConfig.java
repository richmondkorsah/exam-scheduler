package com.richmond.examscheduler.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Who may call the API from a browser.
 *
 * <p>Localhost is always allowed, for development. Any localhost port rather
 * than 5173 alone: Vite moves to 5174 whenever 5173 is already in use, and
 * pinning the port turns that into a 403 on POST with nothing on the page to
 * explain it.
 *
 * <p>Deployments need nothing here. The frontend is served behind rewrites that
 * pass {@code /timetable} and {@code /registration} through to this service, so
 * the browser sees one origin and never sends a preflight. {@code
 * CORS_ALLOWED_ORIGINS} exists for the other arrangement -- a frontend calling
 * this service directly across origins -- and takes a comma-separated list of
 * origins, e.g. {@code https://exams.example.com}.
 */
@Configuration
public class WebConfig implements WebMvcConfigurer {

    private static final String[] DEVELOPMENT = {
            "http://localhost:[*]", "http://127.0.0.1:[*]"
    };

    private final String[] configured;

    public WebConfig(@Value("${CORS_ALLOWED_ORIGINS:}") String origins) {
        this.configured = origins.isBlank()
                ? new String[0]
                : origins.split("\\s*,\\s*");
    }

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        String[] allowed = new String[DEVELOPMENT.length + configured.length];
        System.arraycopy(DEVELOPMENT, 0, allowed, 0, DEVELOPMENT.length);
        System.arraycopy(configured, 0, allowed, DEVELOPMENT.length, configured.length);

        registry.addMapping("/**")
                .allowedOriginPatterns(allowed)
                .allowedMethods("GET", "POST", "OPTIONS")
                // The download's filename lives here; without it the browser
                // saves every schedule as the endpoint name.
                .exposedHeaders("Content-Disposition");
    }
}
