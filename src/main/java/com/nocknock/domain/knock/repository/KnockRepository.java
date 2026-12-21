package com.nocknock.domain.knock.repository;

import com.nocknock.domain.knock.entity.Knock;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.Set;

public interface KnockRepository extends JpaRepository<Knock, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select knock from Knock knock where knock.id = :id and knock.userId = :userId")
    Optional<Knock> findOwnedByIdForUpdate(@Param("id") long id, @Param("userId") long userId);

    @Query("select knock.productId from Knock knock where knock.userId = :userId")
    Set<Long> findDeliveredProductIds(@Param("userId") long userId);

    @Query("select knock.needId from Knock knock where knock.id = :id and knock.userId = :userId")
    Optional<Long> findOwnedNeedId(@Param("id") long id, @Param("userId") long userId);
}
