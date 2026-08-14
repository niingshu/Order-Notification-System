package com.fpt.ordernotification.Repository;

import java.util.Optional;
import java.util.UUID;
import com.fpt.ordernotification.Entity.Orders;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface OrdersRepository extends JpaRepository<Orders, UUID> {

    //SELECT ... FOR UPDATE: the second worker blocks here until the first commits,
    //then reads the new status and skips. the @Query is required because "ForUpdate"
    //is not a derived-query keyword -- bare, it fails at startup as an unknown property
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT o FROM Orders o WHERE o.id = :id")
    Optional<Orders> findByIdForUpdate(@Param("id") UUID id);
}
