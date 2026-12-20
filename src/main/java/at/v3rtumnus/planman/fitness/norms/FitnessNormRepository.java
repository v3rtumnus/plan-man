package at.v3rtumnus.planman.fitness.norms;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface FitnessNormRepository extends JpaRepository<FitnessNorm, Long> {

    List<FitnessNorm> findByTestAndSexAndAgeFromLessThanEqualAndAgeToGreaterThanEqual(NormTest test, Sex sex,
                                                                                       int ageFrom, int ageTo);
}
