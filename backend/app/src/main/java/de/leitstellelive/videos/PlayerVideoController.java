package de.leitstellelive.videos;

import de.leitstellelive.users.RateLimiter;
import de.leitstellelive.users.SessionUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Duration;
import java.util.UUID;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Fenster „Video“: eigene Dateien und YouTube-Links. */
@RestController
@RequestMapping("/api/v1/my-videos")
class PlayerVideoController {

    private static final String LINE = "\\P{Cntrl}*";

    record FileRequest(@NotBlank(message = "Bitte gib dem Video einen Namen.") @Size(max = 60, message = "Der Name darf höchstens 60 Zeichen haben.")
                       @Pattern(regexp = LINE, message = "Steuerzeichen sind nicht erlaubt.") String name, int bytes) {
    }

    record LinkRequest(@NotBlank(message = "Bitte gib dem Video einen Namen.") @Size(max = 60, message = "Der Name darf höchstens 60 Zeichen haben.")
                       @Pattern(regexp = LINE, message = "Steuerzeichen sind nicht erlaubt.") String name,
                       @NotNull(message = "Das ist kein Link zu einem YouTube-Video.") @Pattern(regexp = "[A-Za-z0-9_-]{11}", message = "Das ist kein Link zu einem YouTube-Video.") String youtubeId,
                       boolean portrait) {
    }

    record Started(UUID id) {
    }

    private final PlayerVideos videos;
    private final RateLimiter limiter;

    PlayerVideoController(PlayerVideos videos, RateLimiter limiter) {
        this.videos = videos;
        this.limiter = limiter;
    }

    @GetMapping
    PlayerVideos.Overview overview(@AuthenticationPrincipal SessionUser user) {
        return videos.of(user.id());
    }

    @PostMapping("/files")
    Started begin(@AuthenticationPrincipal SessionUser user, @Valid @RequestBody FileRequest request) {
        limiter.check("videos:" + user.id(), 30, Duration.ofHours(1));
        return new Started(videos.begin(user.id(), request.name().trim(), request.bytes()));
    }

    @PostMapping(value = "/files/{id}/parts", consumes = MediaType.APPLICATION_OCTET_STREAM_VALUE)
    void append(@AuthenticationPrincipal SessionUser user, @PathVariable UUID id, @RequestParam int offset, @RequestBody byte[] part) {
        limiter.check("video-parts:" + user.id(), 120, Duration.ofMinutes(1));
        videos.append(user.id(), id, offset, part);
    }

    @PostMapping("/files/{id}/finish")
    PlayerVideos.Overview finish(@AuthenticationPrincipal SessionUser user, @PathVariable UUID id) {
        return videos.finish(user.id(), id);
    }

    /** Der Inhalt ändert sich nie, darum darf der Browser ihn behalten. */
    @GetMapping("/files/{id}")
    ResponseEntity<Resource> file(@AuthenticationPrincipal SessionUser user, @PathVariable UUID id) {
        PlayerVideos.File file = videos.file(user.id(), id);
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(file.mediaType())).cacheControl(CacheControl.maxAge(Duration.ofDays(30)).cachePrivate().immutable())
                .body(file.content());
    }

    @PostMapping("/links")
    PlayerVideos.Overview addLink(@AuthenticationPrincipal SessionUser user, @Valid @RequestBody LinkRequest request) {
        limiter.check("video-links:" + user.id(), 60, Duration.ofHours(1));
        return videos.addLink(user.id(), request.name().trim(), request.youtubeId(), request.portrait());
    }

    @DeleteMapping("/{id}")
    PlayerVideos.Overview delete(@AuthenticationPrincipal SessionUser user, @PathVariable UUID id) {
        return videos.delete(user.id(), id);
    }
}
