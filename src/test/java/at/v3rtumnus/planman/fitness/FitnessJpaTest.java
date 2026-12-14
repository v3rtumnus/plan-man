package at.v3rtumnus.planman.fitness;

import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.test.context.TestPropertySource;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * JPA slice on H2 with the real fitness changelog and seed (Liquibase), see fitness/test-changelog.xml.
 * Hibernate only adds the tables of other modules ({@code update}), so the fitness tables are Liquibase's.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@DataJpaTest
@TestPropertySource(properties = {
        "spring.liquibase.enabled=true",
        "spring.liquibase.change-log=classpath:fitness/test-changelog.xml",
        "spring.jpa.hibernate.ddl-auto=update",
        "planman.fitness.media-dir=${java.io.tmpdir}/plan-man-fitness-media-test"
})
public @interface FitnessJpaTest {
}
