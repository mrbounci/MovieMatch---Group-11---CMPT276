package com.moviematch.moviematch.models;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;

public interface usersrepository extends JpaRepository<users,Integer> {
    Optional<users> findByUsername(String username);
}
