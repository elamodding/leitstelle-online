package de.leitstellelive.system;

import de.leitstellelive.core.ApiException;
import java.time.Duration;
import java.util.UUID;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/** Das Video für das Fenster über der Karte, auch in Abschnitten. */
@RestController
class VideoController {

    private final WindowVideo videos;

    VideoController(WindowVideo videos) {
        this.videos = videos;
    }

    /** Jedes neue Video hat eine neue Nummer, darum darf der Browser es behalten. */
    @GetMapping("/api/v1/videos/{id}")
    ResponseEntity<Resource> video(@PathVariable UUID id) {
        WindowVideo.Video video = videos.current().filter(v -> v.id().equals(id)).orElseThrow(() -> ApiException.notFound("Dieses Video gibt es nicht mehr."));
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(video.mediaType()))
                .cacheControl(CacheControl.maxAge(Duration.ofDays(30)).cachePrivate().immutable()).body(new FileSystemResource(videos.file(video)));
    }
}
