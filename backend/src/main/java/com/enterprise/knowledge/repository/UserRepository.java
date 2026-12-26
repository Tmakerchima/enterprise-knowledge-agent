package com.enterprise.knowledge.repository;

import com.enterprise.knowledge.domain.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface UserRepository extends JpaRepository<User, UUID> {
    Optional<User> findByEmailIgnoreCase(String email);
    boolean existsByEmailIgnoreCase(String email);
    List<User> findByWorkspaceIdOrderByCreatedAtAsc(UUID workspaceId);
    List<User> findAllByOrderByCreatedAtAsc();
    Optional<User> findByIdAndWorkspaceId(UUID id, UUID workspaceId);
    long countByWorkspaceId(UUID workspaceId);
    long countByWorkspaceIdAndActiveTrue(UUID workspaceId);
}
