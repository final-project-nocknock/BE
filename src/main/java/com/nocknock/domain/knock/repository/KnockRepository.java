package com.nocknock.domain.knock.repository;

import com.nocknock.domain.knock.entity.Knock;
import org.springframework.data.jpa.repository.JpaRepository;

public interface KnockRepository extends JpaRepository<Knock, Long> {
}
