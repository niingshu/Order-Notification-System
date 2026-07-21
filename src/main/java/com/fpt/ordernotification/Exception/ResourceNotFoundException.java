package com.fpt.ordernotification.Exception;

//thrown when a referenced row (user, product, order) does not exist
//extends RuntimeException so @Transactional rolls back automatically
public class ResourceNotFoundException extends RuntimeException {
    public ResourceNotFoundException(String message) {
        super(message);
    }
}
