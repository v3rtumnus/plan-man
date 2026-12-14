package at.v3rtumnus.planman.fitness.catalog.repo;

import at.v3rtumnus.planman.fitness.catalog.entity.Media;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;

public interface MediaRepository extends JpaRepository<Media, String> {

    Optional<Media> findBySha256(String sha256);
}
