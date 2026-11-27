package vn.rikkei.cinemabox.showtime;

import java.time.LocalDateTime;

public class ShowtimeResponse {

    private Long id;
    private String movieTitle;
    private String roomName;
    private LocalDateTime startTime;
    private Long price;
    private Integer availableSeats;

    public ShowtimeResponse() {
    }

    public ShowtimeResponse(Long id, String movieTitle, String roomName,
                            LocalDateTime startTime, Long price,
                            Integer availableSeats) {
        this.id = id;
        this.movieTitle = movieTitle;
        this.roomName = roomName;
        this.startTime = startTime;
        this.price = price;
        this.availableSeats = availableSeats;
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getMovieTitle() {
        return movieTitle;
    }

    public void setMovieTitle(String movieTitle) {
        this.movieTitle = movieTitle;
    }

    public String getRoomName() {
        return roomName;
    }

    public void setRoomName(String roomName) {
        this.roomName = roomName;
    }

    public LocalDateTime getStartTime() {
        return startTime;
    }

    public void setStartTime(LocalDateTime startTime) {
        this.startTime = startTime;
    }

    public Long getPrice() {
        return price;
    }

    public void setPrice(Long price) {
        this.price = price;
    }

    public Integer getAvailableSeats() {
        return availableSeats;
    }

    public void setAvailableSeats(Integer availableSeats) {
        this.availableSeats = availableSeats;
    }
}