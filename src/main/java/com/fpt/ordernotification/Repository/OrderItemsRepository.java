package com.fpt.ordernotification.Repository;

import com.fpt.ordernotification.Entity.OrderItems;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OrderItemsRepository extends JpaRepository<OrderItems, UUID> {

    //derived from the name -- OrderItems has an orderId field, so no @Query is needed
    List<OrderItems> findByOrderId(UUID orderId);
}
