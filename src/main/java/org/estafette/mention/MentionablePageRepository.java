package org.estafette.mention;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

public interface MentionablePageRepository extends JpaRepository<MentionablePage, Long> {

    List<MentionablePage> findAllByOrderByNameAsc();

    boolean existsByNameIgnoreCase(String name);
}
