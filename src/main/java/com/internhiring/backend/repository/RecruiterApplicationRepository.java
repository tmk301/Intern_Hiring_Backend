package com.internhiring.backend.repository;

import com.internhiring.backend.entity.RecruiterApplication;
import com.internhiring.backend.entity.RecruiterApplicationStatus;
import com.internhiring.backend.entity.User;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface RecruiterApplicationRepository extends JpaRepository<RecruiterApplication, Long> {
    @Query("""
            select ra from RecruiterApplication ra
            join fetch ra.applicant
            left join fetch ra.reviewedBy
            order by ra.createdAt desc
            """)
    List<RecruiterApplication> findAllByOrderByCreatedAtDesc();

    @Query("""
            select ra from RecruiterApplication ra
            join fetch ra.applicant
            left join fetch ra.reviewedBy
            where ra.status = :status
            order by ra.createdAt desc
            """)
    List<RecruiterApplication> findByStatusOrderByCreatedAtDesc(@Param("status") RecruiterApplicationStatus status);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select ra from RecruiterApplication ra
            join fetch ra.applicant
            left join fetch ra.reviewedBy
            where ra.id = :id
            """)
    Optional<RecruiterApplication> findByIdForUpdate(@Param("id") Long id);

    @Query("""
            select ra from RecruiterApplication ra
            join fetch ra.applicant a
            where a.id != :applicantId
              and ra.status in :statuses
            """)
    List<RecruiterApplication> findByApplicantIdNotAndStatusIn(
            @Param("applicantId") Long applicantId,
            @Param("statuses") Collection<RecruiterApplicationStatus> statuses);

    Optional<RecruiterApplication> findFirstByApplicantAndStatusOrderByCreatedAtDesc(
            User applicant,
            RecruiterApplicationStatus status);

    Optional<RecruiterApplication> findFirstByApplicantIdAndStatusOrderByCreatedAtDesc(
            Long applicantId,
            RecruiterApplicationStatus status);
}
