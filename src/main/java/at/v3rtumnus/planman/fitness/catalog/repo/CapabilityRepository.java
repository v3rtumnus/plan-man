package at.v3rtumnus.planman.fitness.catalog.repo;

import at.v3rtumnus.planman.fitness.catalog.entity.Capability;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface CapabilityRepository extends JpaRepository<Capability, String> {

    List<Capability> findAllByOrderBySort();
}
