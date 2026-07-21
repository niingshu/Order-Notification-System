package com.fpt.ordernotification.Exception;

//thrown when the request itself is malformed (no items, quantity <= 0)
//distinct from ResourceNotFoundException so the advice can map it to 400 instead of 404
public class InvalidOrderException extends RuntimeException {
    public InvalidOrderException(String message) {
        super(message);
    }
}
