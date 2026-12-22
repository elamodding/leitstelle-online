package de.leitstellelive.geo;

import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
class PlaceController {

    private final PlaceService places;

    PlaceController(PlaceService places) {
        this.places = places;
    }

    @GetMapping("/api/v1/places")
    List<PlaceService.Place> search(@RequestParam String q) {
        return places.search(q);
    }
}
