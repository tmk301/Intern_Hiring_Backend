package com.internhiring.backend.repository;

import com.internhiring.backend.entity.RecruiterStudioTemplate;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface RecruiterStudioTemplateRepository extends JpaRepository<RecruiterStudioTemplate, Long> {

    List<RecruiterStudioTemplate> findByUserIdOrderByCreatedAtDesc(Long userId);

    long countByUserId(Long userId);

    Optional<RecruiterStudioTemplate> findByIdAndUserId(Long id, Long userId);
}
