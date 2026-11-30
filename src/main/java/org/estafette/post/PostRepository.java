package org.estafette.post;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.estafette.user.AppUser;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PostRepository extends JpaRepository<Post, Long> {

    List<Post> findByAuthorOrderByUpdatedAtDesc(AppUser author);

    List<Post> findByStatusInOrderBySubmittedAtAsc(Collection<PostStatus> statuses);

    List<Post> findAllByOrderByUpdatedAtDesc();

    List<Post> findByStatusOrderByScheduledAtAsc(PostStatus status);

    List<Post> findByStatusAndScheduledAtLessThanEqual(PostStatus status, Instant time);

    Optional<Post> findFirstByStatusOrderByScheduledAtAsc(PostStatus status);

    long countByStatus(PostStatus status);

    List<Post> findByLegacyImageFileIsNotNull();
}
