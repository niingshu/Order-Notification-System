package com.fpt.ordernotification.Repository;

import java.util.UUID; 
import com.fpt.ordernotification.Entity.Orders;
import org.springframework.data.jpa.repository.JpaRepository; 

public interface OrdersRepository extends JpaRepository<Orders, UUID> {
}
