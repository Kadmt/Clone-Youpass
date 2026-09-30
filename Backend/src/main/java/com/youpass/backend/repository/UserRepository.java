package com.youpass.backend.repository;

import com.youpass.backend.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface UserRepository extends JpaRepository<User, Long> {
    User findByUsername(String userName);
    Optional<User> findByEmail(String email);


 }
