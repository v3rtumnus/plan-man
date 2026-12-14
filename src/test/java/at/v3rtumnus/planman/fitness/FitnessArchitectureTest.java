package at.v3rtumnus.planman.fitness;

import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

import java.util.Set;

import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAPackage;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideOutsideOfPackage;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

/**
 * Module boundaries of the fitness package (doc/fitness/IMPLEMENTATION_PLAN.md § 2.2).
 * The rules allow an empty package so they hold before the first fitness class exists.
 */
@AnalyzeClasses(packages = "at.v3rtumnus.planman", importOptions = ImportOption.DoNotIncludeTests.class)
class FitnessArchitectureTest {

    private static final String PLANMAN = "at.v3rtumnus.planman..";
    private static final String FITNESS = "at.v3rtumnus.planman.fitness..";
    private static final String EVENTS = "at.v3rtumnus.planman.fitness.events..";
    private static final String ENGINE = "at.v3rtumnus.planman.fitness.engine..";

    /** The only plan-man classes outside the fitness package that fitness may use. */
    private static final Set<String> ALLOWED_OUTBOUND = Set.of(
            "at.v3rtumnus.planman.conf.CurrentUser",
            "at.v3rtumnus.planman.entity.UserProfile",
            "at.v3rtumnus.planman.service.health.AnthropicGateway",
            "at.v3rtumnus.planman.service.notification.NotificationService",
            "at.v3rtumnus.planman.service.JobStatusService");

    @ArchTest
    static final ArchRule onlyEventsAreUsedOutsideFitness = noClasses()
            .that().resideOutsideOfPackage(FITNESS)
            .should().dependOnClassesThat(resideInAPackage(FITNESS).and(resideOutsideOfPackage(EVENTS))
                    .as("reside in fitness outside fitness.events"))
            .allowEmptyShould(true);

    /**
     * Pure Java. Lombok is allowed because it only generates source: its {@code @Generated} marker (which JaCoCo
     * reads) has class retention, so nothing of Lombok is needed at run time.
     */
    @ArchTest
    static final ArchRule engineDependsOnJdkOnly = classes()
            .that().resideInAPackage(ENGINE)
            .should().onlyDependOnClassesThat().resideInAnyPackage("java..", "lombok", ENGINE)
            .allowEmptyShould(true);

    @ArchTest
    static final ArchRule fitnessUsesOnlyAllowedPlanManClasses = classes()
            .that().resideInAPackage(FITNESS)
            .should().onlyDependOnClassesThat(resideOutsideOfPackage(PLANMAN)
                    .or(resideInAPackage(FITNESS))
                    .or(allowedOutbound())
                    .as("reside outside plan-man, in fitness, or are one of " + ALLOWED_OUTBOUND))
            .allowEmptyShould(true);

    private static DescribedPredicate<JavaClass> allowedOutbound() {
        return DescribedPredicate.describe("allowed outbound classes",
                c -> ALLOWED_OUTBOUND.contains(c.getName()));
    }
}
