package com.commitguard.repository;

import com.commitguard.entity.RepositoryEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface RepositoryJpaRepository extends JpaRepository<RepositoryEntity, Long> {

    Optional<RepositoryEntity> findByLocalPath(String localPath);

    boolean existsByLocalPath(String localPath);

    boolean existsByNameIgnoreCase(String name);

    List<RepositoryEntity> findAllByOrderByCreatedAtDesc();
}
