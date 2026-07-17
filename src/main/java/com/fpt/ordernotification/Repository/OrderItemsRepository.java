package com.fpt.ordernotification.Repository;

import com.fpt.ordernotification.Entity.OrderItems;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository; 

public interface OrderItemsRepository extends JpaRepository<OrderItems, UUID> {
}
