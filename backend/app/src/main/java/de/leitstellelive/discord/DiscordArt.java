package de.leitstellelive.discord;

import com.fasterxml.jackson.databind.ObjectMapper;
import de.leitstellelive.discord.DiscordSettings.Look;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.ISnowflake;
import net.dv8tion.jda.api.entities.Icon;
import net.dv8tion.jda.api.exceptions.ErrorResponseException;
import net.dv8tion.jda.api.requests.RestAction;
import net.dv8tion.jda.api.utils.FileUpload;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Lädt die Emojis und Sticker des Spiels auf den Server, das Wichtigste zuerst, soweit Plätze frei sind. Fremde bleiben unberührt.
 * Was der Bot hochgeladen hat, merkt er sich, damit von Hand Gelöschtes nicht von selbst zurückkommt.
 */
@Component
public class DiscordArt {

    /** @param missing vom Team gelöscht, {@code full} = kein Platz mehr auf dem Server */
    public record Progress(boolean on, int done, int all, int missing, boolean full) {
    }

    /** @param notes was zuletzt am Serverprofil geschah oder warum es nicht weitergeht */
    public record State(Progress emojis, Progress stickers, boolean working, Instant checkedAt, List<String> notes) {
    }

    /**
     * @param there    gerade auf dem Server
     * @param gone     war da und wurde dort gelöscht
     * @param replaces normale Emojis, an deren Stelle der Bot es schreibt
     */
    public record Emoji(String name, String file, boolean moving, boolean there, boolean gone, List<String> replaces) {
    }

    record Sticker(String file, String name, String tag, String text) {
    }

    record Pieces(List<String> emojis, List<Sticker> stickers) {
    }

    /** Die Verbindung hat gewechselt, der Server wird neu aufgebaut oder der Schalter ist aus. */
    private static final class Stopped extends RuntimeException {
    }

    private static final Logger LOG = LoggerFactory.getLogger(DiscordArt.class);
    /** Antworten von Discord, wenn alle Plätze für Emojis, animierte Emojis oder Sticker belegt sind. */
    private static final List<Integer> FULL = List.of(30008, 30018, 30039);
    /** Zugriff oder Rechte fehlen, das trifft jedes weitere Bild genauso. */
    private static final List<Integer> DENIED = List.of(10004, 50001, 50013);
    /** So viele Bilder darf Discord ablehnen, danach liegt es nicht mehr am einzelnen Bild. */
    private static final int REFUSALS = 5;
    private static final Duration PAUSE = Duration.ofHours(1);
    static final String EMOJI = "emoji:";
    private static final String STICKER = "sticker:";

    private final DiscordSettings settings;
    private final Pieces pieces;
    private final AtomicBoolean working = new AtomicBoolean();
    /** Zu diesem Server gehört der Stand. */
    private volatile long server;
    private volatile Instant checkedAt;
    private volatile Instant next = Instant.MIN;
    private volatile List<String> notes = List.of();
    private volatile Progress emojis;
    private volatile Progress stickers;
    /** Was beim letzten Blick auf den Server da war. */
    private volatile Collection<Long> present;

    DiscordArt(DiscordSettings settings, ObjectMapper mapper) {
        this.settings = settings;
        try (InputStream in = DiscordArt.class.getResourceAsStream("/discord/bilder.json")) {
            pieces = mapper.readValue(in, Pieces.class);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    Pieces pieces() {
        return pieces;
    }

    boolean begin() {
        return working.compareAndSet(false, true);
    }

    void end() {
        working.set(false);
    }

    boolean working() {
        return working.get();
    }

    /** Nach einer Stunde, nach einem Serverwechsel oder wenn der letzte Lauf unterbrochen wurde. */
    boolean due(long guild) {
        return guild != server || !Instant.now().isBefore(next);
    }

    /** Beim nächsten Takt noch einmal, denn die Einstellungen sind andere. */
    void again() {
        next = Instant.MIN;
    }

    State state(Long guild) {
        Look look = settings.options().look();
        boolean same = guild != null && guild == server;
        return new State(shown(same ? emojis : null, look.emojis(), guild, EMOJI, pieces.emojis().size()),
                shown(same ? stickers : null, look.stickers(), guild, STICKER, pieces.stickers().size()), working(), same ? checkedAt : null,
                same ? notes : List.of());
    }

    List<Emoji> list(Long guild) {
        Map<String, Long> known = guild == null ? Map.of() : settings.objects(guild, EMOJI);
        Collection<Long> seen = guild != null && guild == server ? present : null;
        return pieces.emojis().stream().map(file -> {
            String name = file.substring(0, file.indexOf('.'));
            Long id = known.get(EMOJI + name);
            boolean there = id != null && (seen == null || seen.contains(id));
            return new Emoji(name, file, file.endsWith(".gif"), there, id != null && !there, DiscordIcons.replaces(name));
        }).toList();
    }

    /** Bild eines Emojis, leer für alles, was nicht in der Liste steht. */
    public Optional<byte[]> picture(String file) {
        return pieces.emojis().contains(file) ? Optional.of(DiscordLook.bytes("emojis/" + file)) : Optional.empty();
    }

    private Progress shown(Progress known, boolean on, Long guild, String prefix, int all) {
        return known != null ? new Progress(on, known.done, known.all, known.missing, known.full)
                : new Progress(on, guild == null ? 0 : settings.objects(guild, prefix).size(), all, 0, false);
    }

    /**
     * @param all auch hochladen, was jemand auf dem Server gelöscht hat
     * @param go  falsch, sobald die Verbindung oder der Server wechselt oder der Server neu aufgebaut wird
     */
    void sync(Guild guild, DiscordLook profile, boolean all, BooleanSupplier go) {
        if (server != guild.getIdLong()) {
            emojis = null;
            stickers = null;
            present = null;
            notes = List.of();
            checkedAt = null;
            server = guild.getIdLong();
        }
        // Ändert jemand währenddessen die Einstellungen, setzt again() das wieder zurück.
        next = Instant.now().plus(PAUSE);
        List<String> log = new ArrayList<>();
        try {
            Look look = settings.options().look();
            log.addAll(profile.fill(guild, look));
            notes = List.copyOf(log);
            if (!look.emojis() && !look.stickers()) {
                return;
            }
            if (!guild.getSelfMember().hasPermission(Permission.CREATE_GUILD_EXPRESSIONS)) {
                log.add("Dem Bot fehlt das Recht „Ausdrücke erstellen“. Lade ihn über den Einladungslink noch einmal ein");
                return;
            }
            part("Sticker", log, () -> stickers(guild, all, log, go));
            part("Emojis", log, () -> emojis(guild, all, log, go));
        } catch (RuntimeException e) {
            LOG.warn("Emojis und Sticker nicht hochgeladen: {}", e.toString());
            log.add("Das Hochladen wurde unterbrochen. Der Bot macht später von selbst weiter");
        } finally {
            if (!go.getAsBoolean()) {
                again();
            }
            notes = List.copyOf(log);
            checkedAt = Instant.now();
        }
    }

    /** Scheitern die Sticker, kommen die Emojis trotzdem. */
    private static void part(String what, List<String> log, Runnable work) {
        try {
            work.run();
        } catch (Stopped e) {
            LOG.debug("{}: angehalten", what);
        } catch (ErrorResponseException e) {
            log.add(what + ": Discord hat abgebrochen, " + e.getMeaning() + ". Der Bot versucht es in einer Stunde weiter");
        }
    }

    private void emojis(Guild guild, boolean all, List<String> log, BooleanSupplier go) {
        BooleanSupplier on = () -> go.getAsBoolean() && settings.options().look().emojis();
        Map<String, Long> there = new ConcurrentHashMap<>();
        await(guild.retrieveEmojis(), on).forEach(e -> there.put(e.getName(), e.getIdLong()));
        present = there.values();
        Count count = new Count(guild, there, pieces.emojis().size(), log, on, p -> emojis = p);
        if (all) {
            count.restore(EMOJI);
        }
        for (String file : pieces.emojis()) {
            boolean moving = file.endsWith(".gif");
            String name = file.substring(0, file.indexOf('.'));
            count.add(EMOJI + name, name, moving ? "gif" : "png", () -> guild.createEmoji(name,
                    Icon.from(DiscordLook.bytes("emojis/" + file), moving ? Icon.IconType.GIF : Icon.IconType.PNG)));
        }
    }

    private void stickers(Guild guild, boolean all, List<String> log, BooleanSupplier go) {
        BooleanSupplier on = () -> go.getAsBoolean() && settings.options().look().stickers();
        Map<String, Long> there = new HashMap<>();
        await(guild.retrieveStickers(), on).forEach(s -> there.put(s.getName(), s.getIdLong()));
        Count count = new Count(guild, there, pieces.stickers().size(), log, on, p -> stickers = p);
        if (all) {
            count.restore(STICKER);
        }
        for (Sticker s : pieces.stickers()) {
            count.add(STICKER + s.file.replace(".png", ""), s.name, "sticker", () -> guild.createSticker(s.name, s.text,
                    FileUpload.fromData(DiscordLook.bytes("sticker/" + s.file), s.file), s.tag));
        }
    }

    /** Bremst Discord, dauert eine Antwort Minuten bis Stunden. So lange darf weder das Abschalten noch ein Neuverbinden warten. */
    private static <T> T await(RestAction<T> action, BooleanSupplier on) {
        if (!on.getAsBoolean()) {
            throw new Stopped();
        }
        CompletableFuture<T> answer = action.submit();
        while (true) {
            try {
                return answer.get(5, TimeUnit.SECONDS);
            } catch (TimeoutException e) {
                if (!on.getAsBoolean()) {
                    answer.cancel(true);
                    throw new Stopped();
                }
            } catch (InterruptedException e) {
                answer.cancel(true);
                Thread.currentThread().interrupt();
                throw new Stopped();
            } catch (ExecutionException e) {
                throw e.getCause() instanceof RuntimeException cause ? cause : new IllegalStateException(e.getCause());
            }
        }
    }

    /** Ein Durchgang über eine Art von Bildern. Normale und animierte Emojis haben getrennte Plätze. */
    private final class Count {

        private final long guild;
        private final Map<String, Long> there;
        private final int total;
        private final List<String> log;
        private final BooleanSupplier on;
        private final Consumer<Progress> shown;
        private final Set<String> full = new HashSet<>();
        private int done;
        private int missing;
        private int refused;

        Count(Guild guild, Map<String, Long> there, int total, List<String> log, BooleanSupplier on, Consumer<Progress> shown) {
            this.guild = guild.getIdLong();
            this.there = there;
            this.total = total;
            this.log = log;
            this.on = on;
            this.shown = shown;
        }

        /** Vergisst vorab, was gelöscht wurde. So macht nach einer Unterbrechung auch der stündliche Lauf damit weiter. */
        void restore(String prefix) {
            settings.objects(guild, prefix).forEach((key, id) -> {
                if (!there.containsValue(id)) {
                    settings.forget(guild, key);
                }
            });
        }

        void add(String key, String name, String kind, Supplier<RestAction<? extends ISnowflake>> upload) {
            OptionalLong known = settings.object(guild, key);
            if (known.isPresent() && there.containsValue(known.getAsLong())) {
                done++;
            } else if (there.containsKey(name)) {
                settings.remember(guild, key, there.get(name));
                done++;
            } else if (known.isPresent()) {
                missing++;
            } else if (!full.contains(kind)) {
                try {
                    long id = await(upload.get(), on).getIdLong();
                    there.put(name, id);
                    settings.remember(guild, key, id);
                    done++;
                } catch (ErrorResponseException e) {
                    if (FULL.contains(e.getErrorCode())) {
                        full.add(kind);
                    } else if (e.isServerError() || e.getErrorCode() <= 0 || DENIED.contains(e.getErrorCode()) || ++refused > REFUSALS) {
                        throw e;
                    } else {
                        log.add("„" + name + "“ hat Discord abgelehnt: " + e.getMeaning());
                    }
                }
            }
            shown.accept(new Progress(true, done, total, missing, !full.isEmpty()));
        }
    }
}
