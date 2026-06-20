package com.internhiring.backend.repository;

import com.internhiring.backend.entity.Company;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface CompanyRepository extends JpaRepository<Company, Long> {
    List<Company> findAllByOrderByCreatedAtDesc();

    Optional<Company> findByRecruiterId(Long recruiterId);

    boolean existsByTaxCodeIgnoreCaseAndRecruiterIdNot(String taxCode, Long recruiterId);
    
}
