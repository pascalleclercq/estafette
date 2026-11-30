package org.estafette.user;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

public interface AppUserRepository extends JpaRepository<AppUser, Long> {

    Optional<AppUser> findByUsername(String username);

    boolean existsByUsername(String username);

    List<AppUser> findAllByOrderByDisplayNameAsc();

    /** Notification recipients: active administrators with an email address. */
    List<AppUser> findByRoleAndEnabledTrueAndEmailIsNotNull(Role role);
}
