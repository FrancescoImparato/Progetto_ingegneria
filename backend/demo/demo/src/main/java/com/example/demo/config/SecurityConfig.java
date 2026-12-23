package com.example.demo.config;

import com.example.demo.security.JwtAuthenticationFilter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.annotation.web.configurers.HeadersConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.List;

@Configuration
@EnableMethodSecurity
public class SecurityConfig {

    @Bean
    public SecurityFilterChain filterChain(
            HttpSecurity http,
            JwtAuthenticationFilter jwtFilter) throws Exception {

        return http
            .csrf(AbstractHttpConfigurer::disable)

            .cors(Customizer.withDefaults())

            .headers(h -> h.frameOptions(
                HeadersConfigurer.FrameOptionsConfig::sameOrigin
            ))

            .sessionManagement(sm -> sm.sessionCreationPolicy(
                SessionCreationPolicy.STATELESS
            ))

            // Gestione delle richieste non autenticate
            .exceptionHandling(ex -> ex
                .authenticationEntryPoint(
                    (request, response, exception) -> {
                        response.setStatus(HttpStatus.UNAUTHORIZED.value());
                        response.setHeader("WWW-Authenticate", "Bearer");
                    }
                )
            )

            .authorizeHttpRequests(auth -> auth

                // Autenticazione e console H2
                .requestMatchers(
                    "/api/auth/**",
                    "/h2-console/**"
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