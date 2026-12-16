package at.v3rtumnus.planman.fitness;

/**
 * An expected error of the fitness API, answered as {@code application/problem+json} (RFC 9457). The detail is German
 * because the app may show it.
 */
public class FitnessProblem extends RuntimeException {

    private final int status;
    private final String title;

    public FitnessProblem(int status, String title, String detail) {
        super(detail);
        this.status = status;
        this.title = title;
    }

    public static FitnessProblem badRequest(String detail) {
        return new FitnessProblem(400, "Bad Request", detail);
    }

    public static FitnessProblem notFound(String detail) {
        return new FitnessProblem(404, "Not Found", detail);
    }

    public static FitnessProblem conflict(String detail) {
        return new FitnessProblem(409, "Conflict", detail);
    }

    public static FitnessProblem gone(String detail) {
        return new FitnessProblem(410, "Gone", detail);
    }

    public static FitnessProblem unprocessable(String detail) {
        return new FitnessProblem(422, "Unprocessable Content", detail);
    }

    public int status() {
        return status;
    }

    public String title() {
        return title;
    }
}
