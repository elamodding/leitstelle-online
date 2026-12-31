package de.leitstellelive.admin;

import de.leitstellelive.admin.AuditService.Target;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.system.WindowVideo;
import de.leitstellelive.system.WindowVideo.Video;
import de.leitstellelive.users.SessionUser;
import de.leitstellelive.users.UserService;
import de.leitstellelive.videos.PlayerVideos;
import java.util.Map;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Das Video, das Spieler als Fenster über die Karte legen. */
@RestController
@ConditionalOnWebApplication
@RequestMapping("/api/v1/admin/video")
@Requires(Permission.CONTENT)
public class VideoAdminController {

    /** @param video {@code null}, solange keines hochgeladen ist */
    public record State(Video video, int maxBytes, int partBytes) {
    }

    record Started(UUID id) {
    }

    private final WindowVideo videos;
    private final PlayerVideos players;
    private final UserService users;
    private final PlayerService accounts;
    private final AuditService audit;

    VideoAdminController(WindowVideo videos, PlayerVideos players, UserService users, PlayerService accounts, AuditService audit) {
        this.videos = videos;
        this.players = players;
        this.users = users;
        this.accounts = accounts;
        this.audit = audit;
    }

    @GetMapping
    State state() {
        return new State(videos.current().orElse(null), WindowVideo.MAX_BYTES, WindowVideo.MAX_PART);
    }

    @PostMapping
    @Requires(Permission.CONTENT_VIDEOS)
    Started begin(@RequestParam String name, @RequestParam int bytes) {
        String title = name.trim();
        if (title.isEmpty() || title.length() > 60) {
            throw ApiException.badRequest("Der Name braucht 1 bis 60 Zeichen.");
        }
        return new Started(videos.begin(title, bytes));
    }

    @PostMapping(value = "/{id}/parts", consumes = MediaType.APPLICATION_OCTET_STREAM_VALUE)
    @Requires(Permission.CONTENT_VIDEOS)
    void append(@PathVariable UUID id, @RequestParam int offset, @RequestBody byte[] part) {
        videos.append(id, offset, part);
    }

    @PostMapping("/{id}/finish")
    @Requires(Permission.CONTENT_VIDEOS)
    @Transactional
    public State finish(@AuthenticationPrincipal SessionUser admin, @PathVariable UUID id) {
        Video video = videos.finish(id);
        audit.log(admin, "Video hochgeladen", new Target("video", video.id().toString(), video.name()), null, null, Map.of("bytes", video.bytes()));
        return state();
    }

    /** Wer wie viel Speicher belegt. */
    @GetMapping("/players")
    PlayerVideos.UsageOverview players() {
        return players.usage();
    }

    @GetMapping("/players/{userId}")
    PlayerVideos.Overview player(@PathVariable long userId) {
        return players.of(userId);
    }

    /** Löscht ein Video eines Spielers. */
    @DeleteMapping("/players/{userId}/{id}")
    @Requires(Permission.CONTENT_VIDEOS)
    @Transactional
    public PlayerVideos.Overview deleteOne(@AuthenticationPrincipal SessionUser admin, @PathVariable long userId, @PathVariable UUID id) {
        requireMayJudge(admin, userId);
        PlayerVideos.Video video = players.of(userId).videos().stream().filter(v -> v.id().equals(id)).findFirst()
                .orElseThrow(() -> ApiException.notFound("Dieses Video gibt es nicht mehr."));
        PlayerVideos.Overview left = players.delete(userId, id);
        audit.log(admin, "Video eines Spielers gelöscht", new Target("player", userId, users.profile(userId).name()), null, video, null);
        return left;
    }

    @DeleteMapping("/players/{userId}")
    @Requires(Permission.CONTENT_VIDEOS)
    @Transactional
    public PlayerVideos.UsageOverview deleteAll(@AuthenticationPrincipal SessionUser admin, @PathVariable long userId) {
        requireMayJudge(admin, userId);
        int count = players.deleteAll(userId);
        audit.log(admin, "Alle Videos eines Spielers gelöscht", new Target("player", userId, users.profile(userId).name()), null, null, Map.of("videos", count));
        return players.usage();
    }

    /** Über Teammitglieder entscheiden nur höhere Ränge. */
    private void requireMayJudge(SessionUser admin, long userId) {
        AdminAccess.requireRankOver(admin, userId, accounts.account(userId).role());
    }

    @DeleteMapping
    @Requires(Permission.CONTENT_VIDEOS)
    @Transactional
    public State delete(@AuthenticationPrincipal SessionUser admin) {
        audit.log(admin, "Video gelöscht", new Target("video", "window", videos.delete()), null);
        return state();
    }
}
