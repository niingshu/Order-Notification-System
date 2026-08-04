package com.fpt.ordernotification.Entity;

//use the Lombok library to delete the getters, setters and constructors
//replace with the annotations at the top of the class 
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;
import lombok.NoArgsConstructor;

import org.hibernate.annotations.Generated;
import org.hibernate.generator.EventType;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

@Entity
@Table(name = "orders")
@Getter
@Setter
@NoArgsConstructor
public class Orders {

    @Id 
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name="status", length = 20, nullable = false)
    private String status = "PENDING";

    @Column(name="total_amount", precision = 10, scale = 2, nullable = false)
    private BigDecimal totalAmount;

    //both timestamps are written by the database (DEFAULT on insert, the
    //trg_orders_updated_at trigger on update), so Hibernate has no value for them
    //in memory after a save. @Generated tells it to read the column back, which is
    //what keeps createdAt/updatedAt from being null in the API response.
    @Generated(event = EventType.INSERT)
    @Column(name = "created_at", insertable = false, updatable = false)
    private OffsetDateTime createdAt;

    @Generated(event = {EventType.INSERT, EventType.UPDATE})
    @Column(name = "updated_at", insertable = false, updatable = false)
    private OffsetDateTime updatedAt;

    //getters and setters not needed since we imported the lombok library
}
