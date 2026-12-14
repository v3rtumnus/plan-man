package at.v3rtumnus.planman.fitness.catalog.repo;

import at.v3rtumnus.planman.fitness.catalog.entity.Equipment;
import org.springframework.data.jpa.repository.JpaRepository;
import at.v3rtumnus.planman.fitness.catalog.entity.EquipmentLoadModel;

import java.util.List;
import java.util.Optional;

public interface EquipmentRepository extends JpaRepository<Equipment, Long> {

    List<Equipment> findByUserProfileIdOrderBySort(String userProfileId);

    /** The oldest band set of anyone: its colours are used for the shared exercise figures. */
    Optional<Equipment> findFirstByLoadModelOrderById(EquipmentLoadModel loadModel);
}
