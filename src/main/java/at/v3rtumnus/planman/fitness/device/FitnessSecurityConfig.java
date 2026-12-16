package at.v3rtumnus.planman.fitness.device;

import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.AnonymousAuthenticationFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * The training app's API (§ 6.4): stateless, device token only. Comes before plan-man's own chains, so neither
 * Authelia's Remote-User nor a form login opens {@code /api/fitness/**}, and the token opens nothing else.
 */
@Configuration
public class FitnessSecurityConfig {

    public static final String PAIR_PATH = "/api/fitness/devices/pair";

    @Bean
    @Order(0)
    public SecurityFilterChain fitnessApiFilterChain(HttpSecurity http, DeviceService deviceService)
            throws Exception {
        http
                .securityMatcher("/api/fitness/**")
                .csrf(csrf -> csrf.disable())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .requestCache(cache -> cache.disable())
                .formLogin(form -> form.disable())
                .httpBasic(basic -> basic.disable())
                .logout(logout -> logout.disable())
                .addFilterBefore(new DeviceTokenFilter(deviceService), AnonymousAuthenticationFilter.class)
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(HttpMethod.POST, PAIR_PATH).permitAll()
                        .anyRequest().hasRole(DeviceAuthentication.ROLE))
                .exceptionHandling(ex -> ex
                        .authenticationEntryPoint((request, response, e) -> problem(response, 401, "Unauthorized",
                                "Gerät nicht gekoppelt oder widerrufen. Bitte neu koppeln."))
                        .accessDeniedHandler((request, response, e) -> problem(response, 403, "Forbidden",
                                "Kein Zugriff.")));
        return http.build();
    }

    static void problem(HttpServletResponse response, int status, String title, String detail) throws IOException {
        response.setStatus(status);
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.getWriter().write("{\"type\":\"about:blank\",\"title\":\"" + title + "\",\"status\":" + status
                + ",\"detail\":\"" + detail + "\"}");
    }
}
