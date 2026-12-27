package de.leitstellelive.funds;

import de.leitstellelive.alliances.AllianceProjects;
import de.leitstellelive.alliances.Memberships;
import de.leitstellelive.alliances.Rank.Right;
import de.leitstellelive.alliances.TreasuryService;
import de.leitstellelive.alliances.VehicleGrants;
import de.leitstellelive.alliances.WeeklyGoals;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.rewards.BoosterService;
import de.leitstellelive.rewards.BoosterService.Gift;
import de.leitstellelive.rewards.BoosterService.Kind;
import de.leitstellelive.rewards.BoosterService.Scope;
import java.util.Arrays;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Alles, wofür die Verbundskasse Geld ausgeben kann, auf einen Blick, dazu der Kauf von Verbandsboostern. */
@Service
public class FundsService {

    /** Mehr Credits gibt es aus der Kasse nicht, sonst bezahlte sie sich selbst. */
    static final List<Kind> KINDS = Arrays.stream(Kind.values()).filter(k -> k != Kind.CREDITS).toList();

    /** @param pricePerHour bei der heutigen Zahl der Mitglieder */
    public record BoosterOffer(boolean available, List<Kind> kinds, double factor, long pricePerHour, int maxHours) {
    }

    /**
     * @param grantPercent höchster Zuschuss in Prozent des Fahrzeugpreises
     * @param grantMinDays so lange muss jemand vor dem ersten Antrag dabei sein
     * @param grantPerWeek Höchstsumme je Mitglied in 7 Tagen
     * @param starter      Startpaket für neue Mitglieder, 0 ohne
     */
    public record View(List<AllianceProjects.Project> projects, BoosterOffer boosters, List<VehicleGrants.Grant> grants, long grantPercent, long grantDays, long grantMinDays, long grantPerWeek,
                       long starter, long starterMax, long startersPerDay, List<WeeklyGoals.Goal> goals, long goalDays, long goalMinimum, long goalMaxPool) {
    }

    private final Memberships memberships;
    private final AllianceProjects projects;
    private final VehicleGrants grants;
    private final WeeklyGoals goals;
    private final BoosterService boosters;
    private final TreasuryService treasury;
    private final GameSettings settings;

    FundsService(Memberships memberships, AllianceProjects projects, VehicleGrants grants, WeeklyGoals goals, BoosterService boosters,
                 TreasuryService treasury, GameSettings settings) {
        this.memberships = memberships;
        this.projects = projects;
        this.grants = grants;
        this.goals = goals;
        this.boosters = boosters;
        this.treasury = treasury;
        this.settings = settings;
    }

    public View of(long userId) {
        return ofAlliance(memberships.require(userId).allianceId());
    }

    public View ofAlliance(long allianceId) {
        return new View(projects.of(allianceId), new BoosterOffer(boosters.enabled(), KINDS, settings.getDouble("booster.factor"), price(allianceId),
                (int) settings.getLong("alliance.boosterMaxHours")), grants.of(allianceId), settings.getLong("alliance.grantMaxPercent"),
                settings.getLong("alliance.grantDays"), settings.getLong("alliance.grantMinDays"), settings.getLong("alliance.grantPerWeek"), grants.starter(allianceId), settings.getLong("alliance.starterMax"),
                settings.getLong("alliance.starterPerDay"), goals.of(allianceId), settings.getLong("alliance.goalDays"),
                settings.getLong("alliance.goalMinimum"), settings.getLong("alliance.goalMaxPool"));
    }

    private long price(long allianceId) {
        return settings.getLong("alliance.boosterPrice") + settings.getLong("alliance.boosterPricePerMember") * memberships.memberIds(allianceId).size();
    }

    /** @param price Betrag, den der Spieler gesehen hat. Hat er sich geändert, muss er noch einmal zustimmen */
    @Transactional
    public void buyBooster(long userId, Kind kind, int hours, long price) {
        if (!settings.getBoolean("feature.allianceFunds")) {
            throw ApiException.conflict("Verbandsbooster aus der Kasse sind zurzeit abgeschaltet.");
        }
        if (!KINDS.contains(kind)) {
            throw ApiException.badRequest("Diesen Booster gibt es nicht aus der Verbundskasse.");
        }
        if (hours < 1 || hours > settings.getLong("alliance.boosterMaxHours")) {
            throw ApiException.badRequest("Ein Verbandsbooster läuft 1 bis " + settings.getLong("alliance.boosterMaxHours") + " Stunden.");
        }
        long allianceId = memberships.require(userId, Right.FINANCE).allianceId();
        memberships.lockAlliance(allianceId);
        if (memberships.holdWith(userId, Right.FINANCE).allianceId() != allianceId) {
            throw ApiException.conflict("Du hast den Verbund gewechselt.");
        }
        if (price != price(allianceId) * hours) {
            throw ApiException.conflict("Der Preis hat sich gerade geändert. Bitte prüfe ihn noch einmal.");
        }
        Gift gift = new Gift(kind, Scope.ALLIANCE, settings.getDouble("booster.factor"), hours * 60);
        boosters.startForAlliance(allianceId, userId, gift, BoosterService.TREASURY);
        treasury.book(allianceId, userId, -price, "Verbandsbooster " + kind.label() + ", " + hours + (hours == 1 ? " Stunde" : " Stunden"));
    }
}
