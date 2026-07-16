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

import java.time.OffsetDateTime;
import java.util.UUID;

@Entity
@Table(name = "users")
@Getter
@Setter
@NoArgsConstructor
public class Users {

    @Id 
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name="email", length = 255, nullable = false, unique = true)
    private String email;

    @Column(name="password_hash", length = 255, nullable = false)
    private String passwordHash;

    @Column(name="first_name", length = 100, nullable = false)
    private String firstName;

    @Column(name="last_name", length = 100, nullable = false)
    private String lastName;

    @Column(name = "created_at", insertable = false, updatable = false)
    private OffsetDateTime createdAt;

    @Column(name = "updated_at", insertable = false, updatable = false)
    private OffsetDateTime updatedAt;

    //getters and setters not needed since we imported the lombok library
}
