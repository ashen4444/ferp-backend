package com.ferp.backend.repository;

import com.ferp.backend.entity.User;
import com.ferp.backend.enums.UserRole;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.Collection;
import java.util.List;

public interface UserRepository extends JpaRepository<User, Long> {

    Optional<User> findByUsername(String username);

    boolean existsByUsername(String username);

    boolean existsByRole(UserRole role);

    List<User> findByRoleInOrderByUsernameAsc(
            Collection<UserRole> roles
    );
}