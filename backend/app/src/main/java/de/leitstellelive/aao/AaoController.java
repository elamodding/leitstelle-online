package de.leitstellelive.aao;

import de.leitstellelive.aao.AaoService.Item;
import de.leitstellelive.aao.AaoService.Preset;
import de.leitstellelive.users.SessionUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Jede Änderung antwortet mit der vollständigen Liste. */
@RestController
@RequestMapping("/api/v1/aao")
class AaoController {

    record ItemRequest(@NotBlank(message = "Die Fahrzeugart fehlt.") String kind,
                       @NotBlank(message = "Die Fahrzeugart fehlt.") String key,
                       @Min(value = 1, message = "Die Anzahl muss mindestens 1 sein.")
                       @Max(value = 50, message = "Die Anzahl darf höchstens 50 sein.") int count) {
    }

    record PresetRequest(@NotBlank(message = "Bitte gib der Vorlage einen Namen.")
                         @Size(max = 30, message = "Der Name darf höchstens 30 Zeichen haben.")
                         @Pattern(regexp = "\\P{Cntrl}*", message = "Steuerzeichen sind nicht erlaubt.")
                         String name,
                         @Min(value = 1, message = "Als Taste sind 1 bis 9 möglich.")
                         @Max(value = 9, message = "Als Taste sind 1 bis 9 möglich.") Integer hotkey,
                         @NotNull(message = "Die Farbe fehlt.")
                         @Pattern(regexp = "#[0-9a-fA-F]{6}", message = "Ungültige Farbe.") String color,
                         @NotNull(message = "Bitte wähle mindestens eine Fahrzeugart.")
                         @Size(min = 1, max = 20, message = "Bitte wähle 1 bis 20 Fahrzeugarten.")
                         List<@Valid @NotNull(message = "Ungültige Fahrzeugart.") ItemRequest> items) {
        List<Item> toItems() {
            return items.stream().map(i -> new Item(i.kind, i.key, i.count)).toList();
        }
    }

    record OrderRequest(@NotNull(message = "Die Reihenfolge fehlt.")
                        @Size(max = AaoService.MAX_PRESETS, message = "Zu viele Vorlagen.")
                        List<@NotNull(message = "Ungültige Vorlage.") Long> ids) {
    }

    private final AaoService aao;

    AaoController(AaoService aao) {
        this.aao = aao;
    }

    @PostMapping
    List<Preset> create(@AuthenticationPrincipal SessionUser user, @Valid @RequestBody PresetRequest body) {
        return aao.save(user.id(), null, body.name, body.hotkey, body.color, body.toItems());
    }

    @PutMapping("/{id}")
    List<Preset> update(@AuthenticationPrincipal SessionUser user, @PathVariable long id,
                        @Valid @RequestBody PresetRequest body) {
        return aao.save(user.id(), id, body.name, body.hotkey, body.color, body.toItems());
    }

    @DeleteMapping("/{id}")
    List<Preset> delete(@AuthenticationPrincipal SessionUser user, @PathVariable long id) {
        return aao.delete(user.id(), id);
    }

    @PutMapping("/order")
    List<Preset> reorder(@AuthenticationPrincipal SessionUser user, @Valid @RequestBody OrderRequest body) {
        return aao.reorder(user.id(), body.ids);
    }
}
