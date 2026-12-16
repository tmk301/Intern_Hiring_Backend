package com.internhiring.backend.repository;

import com.internhiring.backend.entity.Company;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface CompanyRepository extends JpaRepository<Company, Long> {
    List<Company> findAllByOrderByCreatedAtDesc();

    Optional<Company> findByRecruiterId(Long recruiterId);

    List<Company> findByRecruiterIdIn(Collection<Long> recruiterIds);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from Company c where c.recruiter.id = :recruiterId")
    Optional<Company> findByRecruiterIdForUpdate(@Param("recruiterId") Long recruiterId);

    boolean existsByTaxCodeIgnoreCaseAndRecruiterIdNot(String taxCode, Long recruiterId);

}
