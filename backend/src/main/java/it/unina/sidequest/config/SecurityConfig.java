package it.unina.sidequest.config;

import it.unina.sidequest.exception.ApiError;
import it.unina.sidequest.security.JwtAuthenticationFilter;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServletResponse;
import tools.jackson.databind.ObjectMapper;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.io.IOException;
import java.util.List;

@Configuration
@EnableMethodSecurity
public class SecurityConfig {

    @Bean
    public SecurityFilterChain filterChain(
            HttpSecurity http,
            JwtAuthenticationFilter jwtFilter, ObjectMapper mapper) throws Exception {

        return http
            .csrf(AbstractHttpConfigurer::disable)

            .cors(Customizer.withDefaults())

            .sessionManagement(sm -> sm.sessionCreationPolicy(
                SessionCreationPolicy.STATELESS
            ))

            .exceptionHandling(ex -> ex
                .authenticationEntryPoint((request, response, exception) -> {
                    response.setHeader("WWW-Authenticate", "Bearer");
                    writeError(response, mapper, HttpStatus.UNAUTHORIZED);
                })
                .accessDeniedHandler((request, response, exception) ->
                    writeError(response, mapper, HttpStatus.FORBIDDEN))
            )

            .authorizeHttpRequests(auth -> auth
                // Solo il dispatch interno del container. Una richiesta diretta resta protetta.
                .requestMatchers(request -> request.getDispatcherType() == DispatcherType.ERROR
                    && "/error".equals(request.getServletPath())).permitAll()

                // Endpoint pubblici di autenticazione
                .requestMatchers(
                    "/api/auth/**"
                ).permitAll()

                // R03 - Esplorazione pubblica delle missioni
                .requestMatchers(
                    HttpMethod.GET,
                    "/api/missions",
                    "/api/missions/{id:[0-9]+}"
                ).permitAll()

                // Consultazione delle proprie missioni
                .requestMatchers(
                    HttpMethod.GET,
                    "/api/missions/mine"
                ).authenticated()

                // Consultazione delle partecipazioni
                .requestMatchers(
                    HttpMethod.GET,
                    "/api/missions/{missionId}/participations"
                ).authenticated()

                // Funzionalità riservate agli amministratori
                .requestMatchers("/api/admin/**")
                .hasRole("ADMIN")

                // Tutte le altre richieste richiedono autenticazione
                .anyRequest().authenticated()
            )

            .addFilterBefore(
                jwtFilter,
                UsernamePasswordAuthenticationFilter.class
            )

            .build();
    }

    private static void writeError(HttpServletResponse response, ObjectMapper mapper, HttpStatus status)
            throws IOException {
        response.setStatus(status.value());
        response.setContentType("application/json");
        mapper.writeValue(response.getOutputStream(), ApiError.forStatus(status.value()));
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {

        CorsConfiguration cfg = new CorsConfiguration();

        cfg.setAllowedOrigins(
            List.of("http://localhost:5173")
        );

        cfg.setAllowedMethods(
            List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS")
        );

        cfg.setAllowedHeaders(List.of("*"));

        UrlBasedCorsConfigurationSource source =
            new UrlBasedCorsConfigurationSource();

        source.registerCorsConfiguration("/**", cfg);

        return source;
    }
}