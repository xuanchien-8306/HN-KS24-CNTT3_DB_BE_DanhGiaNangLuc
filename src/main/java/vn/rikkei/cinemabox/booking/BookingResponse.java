package vn.rikkei.cinemabox.booking;

import java.time.LocalDateTime;

public record BookingResponse(
        Long id,
        Long customerId,
        Long showtimeId,
        Integer quantity,
        Long totalAmount,
        String status,
        String paymentRef,
        LocalDateTime createdAt) {
}
