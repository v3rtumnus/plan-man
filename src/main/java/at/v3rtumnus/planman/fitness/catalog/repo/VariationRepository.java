package at.v3rtumnus.planman.fitness.catalog.repo;

import at.v3rtumnus.planman.fitness.catalog.entity.Variation;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface VariationRepository extends JpaRepository<Variation, Long> {

    List<Variation> findAllByOrderById();
}
