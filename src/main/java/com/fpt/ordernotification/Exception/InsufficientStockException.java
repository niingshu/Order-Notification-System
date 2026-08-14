package com.fpt.ordernotification.Exception;

//thrown when the atomic deduct affects 0 rows -- the order cannot be fulfilled
//must stay unchecked: @Transactional only rolls back automatically on RuntimeException,
//so extending Exception would let process() commit its partial deducts before throwing
public class InsufficientStockException extends RuntimeException {
    public InsufficientStockException(String message) {
        super(message);
    }
}
