package com.fpt.ordernotification.Constant;

//orders.status is VARCHAR(20) with no CHECK constraint, so a typo is written silently
//and then never matches the status guard again. these are the only legal values
public final class OrderStatus {

    public static final String PENDING = "PENDING";
    public static final String CONFIRMED = "CONFIRMED";
    public static final String SHIPPED = "SHIPPED";
    public static final String DELIVERED = "DELIVERED";
    public static final String FAILED = "FAILED";

    //constants holder, never instantiated
    private OrderStatus() {
    }
}
