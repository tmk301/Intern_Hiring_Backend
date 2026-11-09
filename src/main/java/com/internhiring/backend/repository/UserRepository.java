package com.internhiring.backend.repository;

import com.internhiring.backend.entity.JobStatus;
import com.internhiring.backend.entity.Role;
import com.internhiring.backend.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface UserRepository extends JpaRepository<User, Long> {
    Optional<User> findByEmail(String email);

    Optional<User> findBySupabaseId(UUID supabaseId);

    boolean existsByEmail(String email);

    List<User> findByRoleIn(Collection<Role> roles);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            update User u
            set u.isTrusted = true
            where u.id = :recruiterId
              and u.isTrusted = false
              and (
                  select count(j)
                  from Job j
                  where j.recruiter.id = u.id
                    and j.deletedAt is null
                    and j.status = :status
              ) >= :minApprovedJobs
            """)
    int promoteToTrustedIfEligible(
            @Param("recruiterId") Long recruiterId,
            @Param("status") JobStatus status,
            @Param("minApprovedJobs") long minApprovedJobs);
}
