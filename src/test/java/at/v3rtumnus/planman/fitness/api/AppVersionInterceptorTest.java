package at.v3rtumnus.planman.fitness.api;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class AppVersionInterceptorTest {

    @Test
    void comparesDottedVersionsNumerically() {
        assertThat(AppVersionInterceptor.compare("1.0.0", "1.0.0")).isZero();
        assertThat(AppVersionInterceptor.compare("1.0", "1.0.0")).isZero();
        assertThat(AppVersionInterceptor.compare("1.10.0", "1.9.9")).isPositive();
        assertThat(AppVersionInterceptor.compare("0.9.3", "1.0.0")).isNegative();
        assertThat(AppVersionInterceptor.compare("2.0.0-beta", "1.5")).isPositive();
        assertThat(AppVersionInterceptor.compare("dev", "1.0.0")).isNegative();
    }
}
