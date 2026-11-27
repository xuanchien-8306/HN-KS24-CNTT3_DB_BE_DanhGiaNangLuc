package vn.rikkei.cinemabox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import vn.rikkei.cinemabox.booking.BookingRequest;
import vn.rikkei.cinemabox.booking.BookingService;
import vn.rikkei.cinemabox.booking.NotEnoughSeatsException;

@SpringBootTest
@AutoConfigureMockMvc
class CustomerBookingApiTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private BookingService bookingService;

    private Fixture fixture;

    @AfterEach
    void cleanUp() {
        if (fixture == null) {
            return;
        }
        jdbc.update("DELETE FROM bookings WHERE showtime_id = ?", fixture.showtimeId());
        jdbc.update("DELETE FROM showtimes WHERE id = ?", fixture.showtimeId());
        jdbc.update("DELETE FROM customers WHERE id = ?", fixture.customerId());
        jdbc.update("DELETE FROM rooms WHERE id = ?", fixture.roomId());
        jdbc.update("DELETE FROM movies WHERE id = ?", fixture.movieId());
    }

    @Test
    void listsCustomersByIdWithPagingAndDefaults() throws Exception {
        fixture = createFixture(20, 80_000L, "STANDARD");
        MvcResult result = mvc.perform(get("/api/customers").param("size", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(2))
                .andExpect(jsonPath("$.content.length()").value(2))
                .andExpect(jsonPath("$.content[0].fullName").exists())
                .andReturn();

        JsonNode content = objectMapper.readTree(result.getResponse().getContentAsString()).get("content");
        assertThat(content.get(0).get("id").asLong())
                .isLessThan(content.get(1).get("id").asLong());

        mvc.perform(get("/api/customers"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(10));
    }

    @Test
    void outOfRangeCustomerPageIsEmptyAndKeepsTotalCount() throws Exception {
        fixture = createFixture(20, 80_000L, "STANDARD");
        long totalCustomers = jdbc.queryForObject("SELECT COUNT(*) FROM customers", Long.class);

        mvc.perform(get("/api/customers").param("page", "1000").param("size", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(0))
                .andExpect(jsonPath("$.totalElements").value(totalCustomers));
    }

    @Test
    void invalidCustomerPagingAndMalformedJsonUseCommonValidationError() throws Exception {
        fixture = createFixture(20, 80_000L, "STANDARD");
        assertValidationFailure(get("/api/customers").param("page", "-1"));
        assertValidationFailure(get("/api/customers").param("size", "0"));
        assertValidationFailure(get("/api/customers").param("size", "51"));
        assertValidationFailure(get("/api/customers").param("page", "not-a-number"));

        mvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{invalid-json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("VALIDATION_FAILED"));

        mvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(bookingJson(fixture.customerId(), fixture.showtimeId(), 11)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("VALIDATION_FAILED"));
    }

    @Test
    void createsConfirmedBookingAndReducesSeats() throws Exception {
        fixture = createFixture(20, 80_000L, "STANDARD");
        mvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(bookingJson(fixture.customerId(), fixture.showtimeId(), 2)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.customerId").value(fixture.customerId()))
                .andExpect(jsonPath("$.showtimeId").value(fixture.showtimeId()))
                .andExpect(jsonPath("$.quantity").value(2))
                .andExpect(jsonPath("$.totalAmount").value(160_000))
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.paymentRef").isNotEmpty());

        assertThat(availableSeats()).isEqualTo(18);
        assertThat(confirmedBookingCount()).isEqualTo(1);
        assertThat(confirmedBookingsWithoutPaymentRef()).isZero();
    }

    @Test
    void goldMemberGetsTenPercentDiscountRoundedDown() throws Exception {
        fixture = createFixture(20, 10_001L, "GOLD");

        mvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(bookingJson(fixture.customerId(), fixture.showtimeId(), 3)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.totalAmount").value(27_002));

        assertThat(availableSeats()).isEqualTo(17);
    }

    @Test
    void rejectedPaymentDoesNotPersistBookingOrChangeSeats() throws Exception {
        fixture = createFixture(20, 120_000L, "STANDARD");

        mvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(bookingJson(fixture.customerId(), fixture.showtimeId(), 10)))
                .andExpect(status().isPaymentRequired())
                .andExpect(jsonPath("$.error").value("PAYMENT_FAILED"));

        assertThat(availableSeats()).isEqualTo(20);
        assertThat(confirmedBookingCount()).isZero();
    }

    @Test
    void insufficientSeatsReturnsConflictWithoutChangingData() throws Exception {
        fixture = createFixture(1, 80_000L, "STANDARD");

        mvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(bookingJson(fixture.customerId(), fixture.showtimeId(), 2)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("NOT_ENOUGH_SEATS"));

        assertThat(availableSeats()).isEqualTo(1);
        assertThat(confirmedBookingCount()).isZero();
    }

    @Test
    void concurrentBookingsDoNotOversellOrLoseSeatUpdates() throws Exception {
        fixture = createFixture(10, 80_000L, "STANDARD");
        int requestCount = 12;
        CountDownLatch ready = new CountDownLatch(requestCount);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(requestCount);
        List<Future<Boolean>> results = new ArrayList<>();

        try {
            for (int i = 0; i < requestCount; i++) {
                results.add(executor.submit(() -> {
                    ready.countDown();
                    start.await();
                    BookingRequest request = new BookingRequest();
                    request.setCustomerId(fixture.customerId());
                    request.setShowtimeId(fixture.showtimeId());
                    request.setQuantity(2);
                    try {
                        bookingService.createBooking(request);
                        return true;
                    } catch (NotEnoughSeatsException ex) {
                        return false;
                    }
                }));
            }

            ready.await();
            start.countDown();

            long successfulBookings = results.stream().filter(result -> {
                try {
                    return result.get();
                } catch (Exception ex) {
                    throw new AssertionError("Concurrent booking failed unexpectedly", ex);
                }
            }).count();

            assertThat(successfulBookings).isEqualTo(5);
            assertThat(availableSeats()).isEqualTo(0);
            assertThat(confirmedBookingCount()).isEqualTo(5);
            assertThat(confirmedTicketCount() + availableSeats()).isEqualTo(10);
            assertThat(confirmedBookingsWithoutPaymentRef()).isZero();
        } finally {
            executor.shutdownNow();
        }
    }

    private void assertValidationFailure(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder request)
            throws Exception {
        mvc.perform(request)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("VALIDATION_FAILED"));
    }

    private Fixture createFixture(int seats, long price, String memberLevel) {
        String unique = UUID.randomUUID().toString();
        long movieId = insertAndGetId(
                "INSERT INTO movies (title, genre, duration_min, age_rating, release_date) "
                        + "VALUES (?, 'ACTION', 100, 'T13', CURRENT_DATE)",
                "Test movie " + unique);
        long roomId = insertAndGetId(
                "INSERT INTO rooms (name, total_seats) VALUES (?, ?)",
                "Test room " + unique, seats);
        long customerId = insertAndGetId(
                "INSERT INTO customers (full_name, email, member_level) VALUES (?, ?, ?)",
                "Test customer", unique + "@example.com", memberLevel);
        long showtimeId = insertAndGetId(
                "INSERT INTO showtimes (movie_id, room_id, start_time, price, available_seats) "
                        + "VALUES (?, ?, CURRENT_TIMESTAMP, ?, ?)",
                movieId, roomId, price, seats);
        return new Fixture(movieId, roomId, customerId, showtimeId);
    }

    private long insertAndGetId(String sql, Object... values) {
        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbc.update(connection -> {
            PreparedStatement statement = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS);
            for (int i = 0; i < values.length; i++) {
                statement.setObject(i + 1, values[i]);
            }
            return statement;
        }, keyHolder);
        Number key = keyHolder.getKey();
        if (key == null) {
            throw new IllegalStateException("Insert did not return a generated key");
        }
        return key.longValue();
    }

    private String bookingJson(long customerId, long showtimeId, int quantity) {
        return "{\"customerId\":" + customerId
                + ",\"showtimeId\":" + showtimeId
                + ",\"quantity\":" + quantity + "}";
    }

    private int availableSeats() {
        return jdbc.queryForObject(
                "SELECT available_seats FROM showtimes WHERE id = ?", Integer.class, fixture.showtimeId());
    }

    private long confirmedBookingCount() {
        return jdbc.queryForObject(
                "SELECT COUNT(*) FROM bookings WHERE showtime_id = ? AND status = 'CONFIRMED'",
                Long.class, fixture.showtimeId());
    }

    private long confirmedTicketCount() {
        return jdbc.queryForObject(
                "SELECT COALESCE(SUM(quantity), 0) FROM bookings "
                        + "WHERE showtime_id = ? AND status = 'CONFIRMED'",
                Long.class, fixture.showtimeId());
    }

    private long confirmedBookingsWithoutPaymentRef() {
        return jdbc.queryForObject(
                "SELECT COUNT(*) FROM bookings WHERE showtime_id = ? "
                        + "AND status = 'CONFIRMED' AND payment_ref IS NULL",
                Long.class, fixture.showtimeId());
    }

    private record Fixture(long movieId, long roomId, long customerId, long showtimeId) {
    }
}
