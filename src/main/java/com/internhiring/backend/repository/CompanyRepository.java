package com.internhiring.backend.repository;

import com.internhiring.backend.entity.Company;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface CompanyRepository extends JpaRepository<Company, Long> {
    @Query("""
            select c from Company c
            join fetch c.recruiter
            left join fetch c.recruiterApplication
            order by c.createdAt desc
            """)
    List<Company> findAllByOrderByCreatedAtDesc();

    @Query("""
            select c from Company c
            join fetch c.recruiter r
            left join fetch c.recruiterApplication
            where r.id = :recruiterId
            """)
    Optional<Company> findByRecruiterId(@Param("recruiterId") Long recruiterId);

    boolean existsByTaxCodeIgnoreCaseAndRecruiterIdNot(String taxCode, Long recruiterId);
    
}
