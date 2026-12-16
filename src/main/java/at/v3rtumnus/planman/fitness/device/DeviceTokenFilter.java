package at.v3rtumnus.planman.fitness.device;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * Reads {@code Authorization: Bearer <device token>} on {@code /api/fitness/**}. Not a bean: Spring Boot would
 * register a filter bean for every request; only the fitness security chain uses it.
 */
public class DeviceTokenFilter extends OncePerRequestFilter {

    static final String BEARER = "Bearer ";
    static final String APP_VERSION = "X-Fitness-App-Version";

    private final DeviceService deviceService;

    public DeviceTokenFilter(DeviceService deviceService) {
        this.deviceService = deviceService;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String header = request.getHeader("Authorization");
        if (header != null && header.regionMatches(true, 0, BEARER, 0, BEARER.length())) {
            deviceService.authenticate(header.substring(BEARER.length()).trim(), request.getHeader(APP_VERSION))
                    .ifPresent(d -> SecurityContextHolder.getContext()
                            .setAuthentication(new DeviceAuthentication(d.getUserProfileId(), d.getId())));
        }
        chain.doFilter(request, response);
    }
}
