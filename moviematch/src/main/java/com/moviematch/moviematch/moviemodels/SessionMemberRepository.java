package com.moviematch.moviematch.moviemodels;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;


public interface SessionMemberRepository extends JpaRepository<SessionMember, Long> {
    Optional<SessionMember> findBySessionIdAndUserId(Long sessionId, Long userId);
    List<Vote> findBySessionId(Long sessionId);
    List<Vote> findByUserId(Long userId);
    // the two above say Vote but really return SessionMember rows; use these instead
    List<SessionMember> findMembersBySessionIdOrderByUidAsc(Long sessionId);
    List<SessionMember> findMembersByUserId(Long userId);
}