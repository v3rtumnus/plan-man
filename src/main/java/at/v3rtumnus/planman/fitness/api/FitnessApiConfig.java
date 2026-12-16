package at.v3rtumnus.planman.fitness.api;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/** Registers the app-version check for the training app's API. */
@Configuration
public class FitnessApiConfig implements WebMvcConfigurer {

    private final String minAppVersion;

    public FitnessApiConfig(@Value("${planman.fitness.min-app-version:1.0.0}") String minAppVersion) {
        this.minAppVersion = minAppVersion;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new AppVersionInterceptor(minAppVersion)).addPathPatterns("/api/fitness/**");
    }
}
