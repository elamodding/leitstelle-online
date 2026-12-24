package de.leitstellelive.geo;

import de.leitstellelive.routing.LatLon;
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
    List<PlaceService.Place> search(@RequestParam String q, @RequestParam(required = false) Double lat,
                                    @RequestParam(required = false) Double lon) {
        return places.search(q, lat == null || lon == null || Math.abs(lat) > 90 || Math.abs(lon) > 180 ? null
                : new LatLon(lat, lon));
    }
}
