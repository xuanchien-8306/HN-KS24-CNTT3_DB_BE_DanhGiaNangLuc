package vn.rikkei.cinemabox.showtime;

import org.springframework.stereotype.Service;

@Service
public class ShowtimeService {

    private final ShowtimeRepository showtimeRepository;

    public ShowtimeService(ShowtimeRepository showtimeRepository) {
        this.showtimeRepository = showtimeRepository;
    }

    public ShowtimeResponse getShowtimeById(Long id) {

        Showtime showtime = showtimeRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Showtime not found"));

        ShowtimeResponse response = new ShowtimeResponse();

        response.setId(showtime.getId());
        response.setMovieTitle(showtime.getMovie().getTitle());
        response.setRoomName(showtime.getRoom().getName());
        response.setStartTime(showtime.getStartTime());
        response.setPrice(showtime.getPrice());
        response.setAvailableSeats(showtime.getAvailableSeats());

        return response;
    }
}