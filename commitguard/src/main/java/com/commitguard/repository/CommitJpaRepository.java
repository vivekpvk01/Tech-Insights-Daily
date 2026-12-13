package com.commitguard.repository;

import com.commitguard.entity.CommitEntity;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface CommitJpaRepository extends JpaRepository<CommitEntity, Long> {

    Page<CommitEntity> findByRepositoryIdOrderByCommittedAtDesc(Long repositoryId, Pageable pageable);

    List<CommitEntity> findByRepositoryId(Long repositoryId);

    @Query("SELECT DISTINCT c FROM CommitEntity c LEFT JOIN FETCH c.files "
            + "WHERE c.repository.id = :repoId ORDER BY c.committedAt DESC")
    List<CommitEntity> findWithFilesByRepositoryId(@Param("repoId") Long repoId);

    long countByRepositoryId(Long repositoryId);

    @Modifying
    @Query("DELETE FROM CommitEntity c WHERE c.repository.id = :repoId")
    void deleteByRepositoryId(@Param("repoId") Long repoId);
}
