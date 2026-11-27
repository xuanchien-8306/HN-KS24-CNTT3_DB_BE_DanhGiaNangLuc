package vn.rikkei.cinemabox.booking;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Objects;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.rikkei.cinemabox.common.ResourceNotFoundException;
import vn.rikkei.cinemabox.customer.Customer;
import vn.rikkei.cinemabox.customer.CustomerRepository;
import vn.rikkei.cinemabox.payment.PaymentGateway;
import vn.rikkei.cinemabox.showtime.Showtime;
import vn.rikkei.cinemabox.showtime.ShowtimeRepository;

@Service
public class BookingService {

    private final BookingRepository bookingRepository;
    private final CustomerRepository customerRepository;
    private final ShowtimeRepository showtimeRepository;
    private final PaymentGateway paymentGateway;

    public BookingService(BookingRepository bookingRepository,
                          CustomerRepository customerRepository,
                          ShowtimeRepository showtimeRepository,
                          PaymentGateway paymentGateway) {
        this.bookingRepository = bookingRepository;
        this.customerRepository = customerRepository;
        this.showtimeRepository = showtimeRepository;
        this.paymentGateway = paymentGateway;
    }

    @Transactional
    public BookingResponse createBooking(BookingRequest request) {
        Customer customer = customerRepository.findById(request.getCustomerId())
                .orElseThrow(() -> new ResourceNotFoundException("Customer not found"));
        Showtime showtime = showtimeRepository.findByIdForUpdate(request.getShowtimeId())
                .orElseThrow(() -> new ResourceNotFoundException("Showtime not found"));

        if (showtime.getAvailableSeats() < request.getQuantity()) {
            throw new NotEnoughSeatsException("Not enough seats available");
        }

        long totalAmount = calculateTotalAmount(showtime, customer, request.getQuantity());
        String paymentRef = Objects.requireNonNull(
                paymentGateway.charge(customer.getId(), totalAmount),
                "Payment gateway returned no payment reference");

        showtime.setAvailableSeats(showtime.getAvailableSeats() - request.getQuantity());

        Booking booking = new Booking();
        booking.setCustomer(customer);
        booking.setShowtime(showtime);
        booking.setQuantity(request.getQuantity());
        booking.setTotalAmount(totalAmount);
        booking.setStatus("CONFIRMED");
        booking.setPaymentRef(paymentRef);

        Booking savedBooking = bookingRepository.save(booking);
        return new BookingResponse(
                savedBooking.getId(),
                customer.getId(),
                showtime.getId(),
                savedBooking.getQuantity(),
                savedBooking.getTotalAmount(),
                savedBooking.getStatus(),
                savedBooking.getPaymentRef(),
                savedBooking.getCreatedAt()
        );
    }

    private long calculateTotalAmount(Showtime showtime, Customer customer, int quantity) {
        BigDecimal amount = BigDecimal.valueOf(showtime.getPrice())
                .multiply(BigDecimal.valueOf(quantity));
        if ("GOLD".equals(customer.getMemberLevel())) {
            amount = amount.multiply(new BigDecimal("0.90"));
        }
        return amount.setScale(0, RoundingMode.DOWN).longValueExact();
    }
}
