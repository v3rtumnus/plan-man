package at.v3rtumnus.planman.fitness.api;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.MediaType;
import org.springframework.web.servlet.HandlerInterceptor;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * Every app request carries {@code X-Fitness-App-Version}; an app older than {@code minAppVersion} gets 426 and
 * updates between sessions (§ 6.3).
 */
public class AppVersionInterceptor implements HandlerInterceptor {

    public static final String HEADER = "X-Fitness-App-Version";

    private final String minAppVersion;

    public AppVersionInterceptor(String minAppVersion) {
        this.minAppVersion = minAppVersion;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)
            throws IOException {
        String version = request.getHeader(HEADER);
        if (version == null || version.isBlank()) {
            write(response, 400, "Bad Request", "Header " + HEADER + " fehlt.");
            return false;
        }
        if (compare(version, minAppVersion) < 0) {
            write(response, 426, "Upgrade Required", "Neue Version – bitte neu laden.");
            return false;
        }
        return true;
    }

    /** Numeric comparison of dotted versions; missing or non-numeric parts count as 0. */
    static int compare(String a, String b) {
        String[] x = a.trim().split("\\.");
        String[] y = b.trim().split("\\.");
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            int diff = Integer.compare(part(x, i), part(y, i));
            if (diff != 0) {
                return diff;
            }
        }
        return 0;
    }

    private static int part(String[] parts, int i) {
        if (i >= parts.length) {
            return 0;
        }
        String digits = parts[i].replaceAll("\\D.*$", "");
        return digits.isEmpty() ? 0 : Integer.parseInt(digits);
    }

    private static void write(HttpServletResponse response, int status, String title, String detail)
            throws IOException {
        response.setStatus(status);
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.getWriter().write("{\"type\":\"about:blank\",\"title\":\"" + title + "\",\"status\":" + status
                + ",\"detail\":\"" + detail + "\"}");
    }
}
