package com.nocknock.domain.knock.repository;

import com.nocknock.domain.knock.entity.Knock;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Set;

public interface KnockRepository extends JpaRepository<Knock, Long> {

    @Query("select knock.productId from Knock knock where knock.userId = :userId")
    Set<Long> findDeliveredProductIds(@Param("userId") long userId);
}
