package org.estafette.facebook;

import org.springframework.data.jpa.repository.JpaRepository;

public interface FacebookConnectionRepository extends JpaRepository<FacebookConnection, Long> {
}
