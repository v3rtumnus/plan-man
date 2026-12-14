package at.v3rtumnus.planman.fitness.catalog.repo;

import at.v3rtumnus.planman.fitness.catalog.entity.BandLevel;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface BandLevelRepository extends JpaRepository<BandLevel, Long> {

    List<BandLevel> findByUserProfileIdOrderBySort(String userProfileId);
}
