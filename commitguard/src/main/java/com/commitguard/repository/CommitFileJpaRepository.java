package com.commitguard.repository;

import com.commitguard.entity.CommitFileEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CommitFileJpaRepository extends JpaRepository<CommitFileEntity, Long> {

    @Modifying
    @Query("DELETE FROM CommitFileEntity cf WHERE cf.commit.repository.id = :repoId")
    void deleteByRepositoryId(@Param("repoId") Long repoId);
}
