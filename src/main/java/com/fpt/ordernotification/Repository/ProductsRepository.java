package com.fpt.ordernotification.Repository;

import com.fpt.ordernotification.Entity.Products;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository; 

public interface ProductsRepository extends JpaRepository<Products, UUID> {
}
