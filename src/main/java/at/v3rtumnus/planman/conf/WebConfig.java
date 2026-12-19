package at.v3rtumnus.planman.conf;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.CacheControl;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.springframework.web.servlet.resource.ResourceUrlEncodingFilter;
import org.springframework.web.servlet.resource.VersionResourceResolver;

import java.time.Duration;

@Configuration
@EnableWebMvc
public class WebConfig implements WebMvcConfigurer {

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        registry.addMapping("/**").allowedMethods("GET", "POST", "DELETE", "PUT");
    }

    /**
     * Static files are cached by the browser for a year. Template links (@{/resources/...}) carry a
     * hash of the file's content (bootstrap.min-3f2a….css), so a changed file gets a new URL; CSS
     * url(...) references (icon fonts) are rewritten the same way. Without this every page view
     * reloaded ~1.1 MB of vendor files, slow on a phone over mobile data.
     * Unversioned references (PWA icons in manifest.webmanifest and sw.js) are cached a year too:
     * give a changed icon a new file name.
     * @EnableWebMvc switches off spring.web.resources.*, so this lives here and not in properties.
     */
    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        registry.addResourceHandler(
                "/resources/**")
                .addResourceLocations("classpath:/static/")
                .setCacheControl(CacheControl.maxAge(Duration.ofDays(365)).cachePublic())
                .resourceChain(true)
                .addResolver(new VersionResourceResolver().addContentVersionStrategy("/**"));
    }

    /** Lets Thymeleaf's @{...} links resolve to the versioned URLs above. */
    @Bean
    public ResourceUrlEncodingFilter resourceUrlEncodingFilter() {
        return new ResourceUrlEncodingFilter();
    }
}
