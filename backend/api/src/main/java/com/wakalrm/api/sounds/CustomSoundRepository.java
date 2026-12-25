package com.wakalrm.api.sounds;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface CustomSoundRepository extends JpaRepository<CustomSoundEntity, UUID> {

    List<CustomSoundEntity> findAllByOwnerIdAndActiveTrueOrderByCreatedAtDesc(UUID ownerId);

    Optional<CustomSoundEntity> findByIdAndActiveTrue(UUID id);
}
