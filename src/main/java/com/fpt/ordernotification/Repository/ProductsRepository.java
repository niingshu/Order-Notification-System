package com.fpt.ordernotification.Repository;

import com.fpt.ordernotification.Entity.Products;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ProductsRepository extends JpaRepository<Products, UUID> {

    //the stock >= :quantity guard makes check-and-deduct one atomic statement, so
    //concurrent orders can never oversell. returns rows affected: 0 = not enough stock.
    //clearAutomatically is omitted deliberately -- the worker never loads a Products entity
    @Modifying
    @Query(value = "UPDATE products SET stock = stock - :quantity WHERE id = :productId AND stock >= :quantity",
           nativeQuery = true)
    int deductStock(@Param("productId") UUID productId, @Param("quantity") Integer quantity);
}
