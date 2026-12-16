package at.v3rtumnus.planman.fitness.device.repo;

import at.v3rtumnus.planman.fitness.device.entity.Device;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface DeviceRepository extends JpaRepository<Device, Long> {

    Optional<Device> findByTokenSha256(String tokenSha256);

    List<Device> findByUserProfileIdOrderByCreatedAtDesc(String userProfileId);
}
