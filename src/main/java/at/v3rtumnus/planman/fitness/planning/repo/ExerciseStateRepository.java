package at.v3rtumnus.planman.fitness.planning.repo;

import at.v3rtumnus.planman.fitness.planning.entity.ExerciseStateEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ExerciseStateRepository extends JpaRepository<ExerciseStateEntity, ExerciseStateEntity.Key> {

    List<ExerciseStateEntity> findByUserProfileId(String userProfileId);
}
