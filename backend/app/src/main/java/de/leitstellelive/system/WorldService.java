package de.leitstellelive.system;

import de.leitstellelive.geo.PlaceService;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.discord.DiscordOffers;
import de.leitstellelive.economy.Prices;
import de.leitstellelive.creators.CreatorService;
import de.leitstellelive.events.EventService.PlayerEvent;
import de.leitstellelive.events.EventService;
import de.leitstellelive.missions.SharedMissions;
import de.leitstellelive.news.NewsService;
import de.leitstellelive.news.PopupService;
import de.leitstellelive.quests.HolidayCalendar;
import de.leitstellelive.ranks.RankService;
import de.leitstellelive.recruiting.AiRater;
import de.leitstellelive.rewards.RewardService;
import de.leitstellelive.staff.GlobalSchools;
import de.leitstellelive.speech.SpeechService;
import de.leitstellelive.support.TicketService;
import de.leitstellelive.team.TeamApplications;
import de.leitstellelive.tutorial.PracticeSites;
import de.leitstellelive.vehicles.CallsignService;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

/**
 * Alles, was das Team für die ganze Spielwelt einstellt: Grenzwerte, Funktionen, Events, Ankündigungen. Der Client lädt
 * es nach der Nachricht {@code world.changed} neu.
 */
@Service
public class WorldService {

    public record SchemeName(String key, String name) {
    }

    /**
     * @param limits        Grenzwerte und Faktoren, nur zur Anzeige. Geprüft wird immer auf dem Server
     * @param features      abschaltbare Funktionen, {@code aiRating}: eine KI bewertet Öffentlichkeitsarbeit, {@code realVoices}: es gibt
     *                      Aufnahmen der Stimmen am Telefon
     * @param snippets      Textbausteine für Rückmeldungen
     * @param maintenanceAt geplanter Beginn einer Wartung
     * @param updateAt      seit wann ein Update ansteht oder läuft
     * @param plannedUpdateAt Termin eines geplanten Updates
     * @param newsAt        letzte Veröffentlichung einer Neuigkeit
     * @param ranks         Ränge der Spieler, vom niedrigsten zum höchsten
     * @param staffRanks    Namen der Teamränge, leer, wenn sie niemand sehen soll
     * @param rewards       tägliche und besondere Belohnungen, Booster
     * @param practiceSites Bauplätze der Übungsstadt
     * @param creator       der Spieler hat einen eigenen Creator-Code
     * @param globalSchools Schulen des Teams mit ihren Terminen
     * @param video         Video für das Fenster über der Karte, {@code null} ohne eines
     * @param discord       was Discord dem Spieler gerade bringt, {@code null} ohne etwas
     */
    public record World(Map<String, Number> limits, Map<String, Boolean> features, List<String> snippets,
                        List<SchemeName> callsignSchemes, List<SharedMissions.MajorTemplate> majorTemplates,
                        List<PlayerEvent> events, List<NewsService.Banner> banners, List<PopupService.Shown> popups, Instant maintenanceAt, Instant updateAt, Instant plannedUpdateAt,
                        Instant newsAt, long unreadTickets, List<RankService.Rank> ranks,
                        List<RankService.StaffRank> staffRanks, RewardService.Rewards rewards,
                        List<PracticeSites.Site> practiceSites, boolean creator, List<GlobalSchools.School> globalSchools,
                        List<HolidayCalendar.Phase> holidays, UUID video, DiscordOffers.Offer discord) {
    }

    private final GameSettings settings;
    private final Prices prices;
    private final CallsignService callsigns;
    private final SharedMissions shared;
    private final EventService events;
    private final CreatorService creators;
    private final NewsService news;
    private final PopupService popups;
    private final TicketService tickets;
    private final AiRater ai;
    private final RankService ranks;
    private final RewardService rewards;
    private final PracticeSites practice;
    private final GlobalSchools schools;
    private final UpdateNotice update;
    private final HolidayCalendar holidays;
    private final SpeechService speech;
    private final WindowVideo video;
    private final ObjectProvider<DiscordOffers> discord;
    private final TeamApplications applications;

    WorldService(GameSettings settings, Prices prices, CallsignService callsigns, SharedMissions shared,
                 EventService events, NewsService news, PopupService popups, TicketService tickets, AiRater ai, RankService ranks,
                 RewardService rewards, PracticeSites practice, CreatorService creators, GlobalSchools schools, UpdateNotice update, HolidayCalendar holidays, SpeechService speech, WindowVideo video, ObjectProvider<DiscordOffers> discord, TeamApplications applications) {
        this.applications = applications;
        this.discord = discord;
        this.video = video;
        this.speech = speech;
        this.holidays = holidays;
        this.update = update;
        this.schools = schools;
        this.creators = creators;
        this.settings = settings;
        this.prices = prices;
        this.callsigns = callsigns;
        this.shared = shared;
        this.events = events;
        this.news = news;
        this.popups = popups;
        this.tickets = tickets;
        this.ai = ai;
        this.ranks = ranks;
        this.rewards = rewards;
        this.practice = practice;
    }

    public World of(long userId) {
        Map<String, Number> limits = new TreeMap<>(Map.of(
                "foundingCost", settings.getLong("alliance.foundingCost"),
                "maxMembers", settings.getLong("alliance.maxMembers"),
                "majorMinMembers", settings.getLong("alliance.majorMinMembers"),
                "maxMajors", settings.getLong("alliance.maxMajors"),
                "ownerShare", settings.getDouble("alliance.ownerShare"),
                "missionsPerStation", settings.getLong("missions.perStation"),
                "vehiclesPerExtra", settings.getLong("missions.vehiclesPerExtra"),
                "courseFactor", settings.getDouble("trainings.durationFactor")));
        limits.put("eventMaxMinutes", settings.getLong("alliance.eventMaxMinutes"));
        limits.put("eventInterval", settings.getLong("alliance.eventIntervalSeconds"));
        limits.put("eventMaxOpen", settings.getLong("alliance.eventMaxOpen"));
        limits.put("eventMaxKm", settings.getLong("alliance.eventMaxRadiusKm"));
        limits.put("eventMinMembers", settings.getLong("alliance.eventMinMembers"));
        limits.put("eventCostPerMinute", settings.getLong("alliance.eventCostPerMinute"));
        limits.put("eventBonus", settings.getLong("alliance.eventBonusPercent"));
        limits.put("eventLeftover", settings.getLong("alliance.eventLeftoverMinutes"));
        limits.put("allianceMissionKm", settings.getLong("alliance.missionKm"));
        limits.put("thwMissionKm", settings.getLong("alliance.thwMissionKm"));
        limits.put("salary", settings.getLong("staff.salary"));
        limits.put("staffMoveFee", settings.getLong("staff.moveFee"));
        limits.put("salaryHours", settings.getLong("staff.salaryHours"));
        limits.put("campaignCost", settings.getLong("campaigns.costPerDay"));
        limits.put("campaignPlanCost", settings.getLong("campaigns.planCostPerDay"));
        limits.put("campaignHours", settings.getLong("campaigns.stepHours"));
        limits.put("doctorCost", settings.getLong("economy.doctorCost"));
        limits.put("airHornCost", settings.getLong("economy.airHornCost"));
        limits.put("campaignMembers", settings.getDouble("campaigns.membersPerDay"));
        limits.put("turnoutMin", settings.getLong("volunteer.turnoutMinSeconds"));
        limits.put("turnoutMax", settings.getLong("volunteer.turnoutMaxSeconds"));
        limits.put("dutyMin", settings.getLong("volunteer.dutyMinSeconds"));
        limits.put("dutyMax", settings.getLong("volunteer.dutyMaxSeconds"));
        limits.put("courseSharing", settings.getBoolean("trainings.sharing") ? 1 : 0);
        limits.put("courseMaxWait", 60 * settings.getLong("trainings.maxWaitHours"));
        limits.put("courseMaxFee", settings.getLong("trainings.maxFee"));
        for (String org : List.of("fire", "ems", "police", "other")) {
            limits.put(org + "TurnoutMin", settings.getLong("turnout." + org + "MinSeconds"));
            limits.put(org + "TurnoutMax", settings.getLong("turnout." + org + "MaxSeconds"));
        }
        limits.put("containerSeconds", settings.getLong("turnout.containerSeconds"));
        limits.put("prealertMinutes", settings.getLong("turnout.prealertMinutes"));
        limits.put("maxRoadKm", settings.getLong("missions.maxRoadKm"));
        limits.put("globalMaxRoadKm", settings.getLong("global.maxRoadKm"));
        limits.put("minBreathing", settings.getLong("volunteer.minBreathing"));
        limits.put("pauseMinutes", settings.getLong("volunteer.pauseMinutes"));
        limits.put("buildTimeFactor", settings.getDouble("construction.timeFactor"));
        limits.put("buildMaxHours", settings.getLong("construction.maxHours"));
        limits.put("serviceKm", settings.getLong("maintenance.intervalKm"));
        limits.put("followUps", settings.getLong("missions.followUps"));
        limits.put("treatmentMinPatients", settings.getLong("treatment.minPatients"));
        limits.put("pumpMaxFactor", settings.getDouble("missions.pumpMaxFactor"));
        limits.put("skipPerMinute", settings.getLong("construction.skipPerMinute"));
        limits.put("refundHours", settings.getLong("demolition.refundHours"));
        limits.put("demolitionPercent", settings.getLong("demolition.feePercent"));
        limits.put("switchHours", settings.getLong("volunteer.switchHours"));
        limits.put("buildingFactor", prices.buildingFactor());
        limits.put("vehicleFactor", prices.vehicleFactor());
        limits.put("freeStations", settings.getLong("game.freeStations"));
        limits.put("maxSpeed", settings.getDouble("game.maxSpeed"));
        limits.put("missionSeconds", settings.getLong("missions.intervalSeconds"));
        limits.put("responseMinutes", settings.getLong("stats.responseMinutes"));
        double radius = settings.getDouble("missions.radiusMeters");
        limits.put("missionRadius", radius);
        limits.put("terrainRadius", PlaceService.terrainReach(radius));
        limits.put("callBonus", settings.getDouble("calls.bonus"));
        limits.put("extraBonus", settings.getDouble("missions.extraBonus"));
        limits.put("breathingSpeed", settings.getDouble("missions.breathingSpeed"));
        limits.put("standbyVehicles", settings.getLong("aid.standby"));
        limits.put("leaderBonus", settings.getDouble("missions.leaderBonus"));
        limits.put("leaderVehicles", settings.getLong("missions.leaderVehicles"));
        limits.put("soundPacks", settings.getLong("sounds.maxPacks"));
        limits.put("soundFiles", settings.getLong("sounds.maxFiles"));
        limits.put("soundMegabytes", settings.getLong("sounds.maxMegabytes"));
        limits.put("soundSeconds", settings.getLong("sounds.maxSeconds"));
        limits.put("graphicPacks", settings.getLong("graphics.maxPacks"));
        limits.put("graphicImages", settings.getLong("graphics.maxImages"));
        limits.put("graphicMegabytes", settings.getLong("graphics.maxMegabytes"));
        limits.put("graphicLights", settings.getLong("graphics.maxLights"));
        limits.put("graphicRotors", settings.getLong("graphics.maxRotors"));
        limits.put("graphicFrames", settings.getLong("graphics.maxFrames"));
        limits.put("videoFiles", settings.getLong("videos.maxFiles"));
        limits.put("videoMegabytes", settings.getLong("videos.maxMegabytes"));
        limits.put("videoLinks", settings.getLong("videos.maxLinks"));
        limits.put("plannedSites", settings.getLong("sites.max"));
        limits.put("blueprints", settings.getLong("blueprints.max"));
        for (String size : List.of("Car", "Van", "Truck", "Heavy")) {
            limits.put("speed" + size, settings.getLong("speed." + size.toLowerCase(Locale.ROOT)));
        }
        limits.put("loanDays", settings.getLong("trade.loanDays"));
        limits.put("stagingAreas", settings.getLong("staging.max"));
        limits.put("globalStagingHours", settings.getLong("global.stagingHours"));
        limits.put("dispatchers", settings.getLong("dispatch.maxPerCenter"));
        limits.put("dispatchPerDay", settings.getLong("dispatch.perDay"));
        limits.put("dispatchTrainingMinutes", settings.getDouble("dispatch.trainingMinutes") * settings.getDouble("trainings.durationFactor"));
        limits.put("dispatchCredits", settings.getDouble("dispatch.creditsFactor"));
        limits.put("dispatchInterval", settings.getLong("dispatch.intervalMinutes"));
        for (int level = 2; level <= 5; level++) {
            limits.put("dispatchLevel" + level, settings.getLong("dispatch.level" + level));
        }
        limits.put("dispatchLevelMissions", settings.getLong("dispatch.levelMissions"));
        limits.put("dispatchLevelCredits", settings.getDouble("dispatch.levelCredits"));
        limits.put("dispatchLeadMissions", settings.getLong("dispatch.leadMissions"));
        limits.put("dispatchFocusCredits", settings.getDouble("dispatch.focusCredits"));
        limits.put("dispatchFocusCost", settings.getLong("dispatch.focusCost"));
        limits.put("dispatchFocusMinutes", settings.getDouble("dispatch.focusMinutes") * settings.getDouble("trainings.durationFactor"));
        limits.put("clinicGroupMax", settings.getBoolean("feature.clinics") ? settings.getLong("clinic.groupMax") : 0);
        limits.put("clinicGroupWalkIns", settings.getLong("clinic.groupWalkIns"));
        limits.put("clinicGroupSpeed", settings.getLong("clinic.groupSpeed"));
        limits.put("checkpointMinutes", settings.getLong("checkpoint.maxMinutes"));
        limits.put("checkpointCredits", settings.getDouble("checkpoint.creditsPerMinute") * settings.getDouble("economy.missionCreditsFactor"));
        limits.put("planBonus", settings.getLong("plans.bonusPercent"));
        limits.put("rendezvousSeconds", settings.getBoolean("transport.rendezvous") ? Math.max(1, settings.getLong("transport.rendezvousMinutes") * 60) : 0);
        limits.put("reliefBonus", settings.getLong("plans.reliefPercent"));
        limits.put("exercisesPerDay", settings.getLong("exercise.perDay"));
        limits.put("updateNoticeMinutes", settings.getLong("updates.noticeMinutes"));
        limits.put("updateFinishes", settings.getBoolean("updates.finishMissions") ? 1 : 0);
        limits.put("ticketImages", settings.getLong("tickets.images"));
        limits.put("dispatcherCost", settings.getLong("dispatch.hireCost"));
        Map<String, Boolean> features = new TreeMap<>();
        for (String key : List.of("map3d", "chat", "allianceBuildings", "allianceMap", "majorMissions", "allianceEvents", "globalMissions", "allianceAds", "tickets", "emergencyCalls",
                "graphicPacks", "graphicGallery", "imageSearch", "videoWindow", "playerVideos", "youtubeVideos", "runGame", "streamDeck", "deviceData", "soundPacks", "soundGallery", "callTalk", "dailyRewards", "boosters", "dispatchCenter", "radioVoice", "phoneVoice", "onlineList", "quests", "staging", "weather", "checkpoints", "exercises", "patrols", "traffic", "allianceBoard", "medals", "friends", "sitePlans", "blueprints", "vehicleTrade", "bank", "refits", "restock", "fireWatch", "maintenance", "stationCover", "staffMoves", "ownMissions", "clinics", "preannounce", "treatmentPosts", "missionPlans", "missionBoards", "allianceFunds", "ticketRating")) {
            features.put(key, settings.getBoolean("feature." + key));
        }
        features.put("aiRating", ai.active());
        features.put("ticketAi", ai.active() && settings.getBoolean("feature.ticketAi"));
        features.put("realVoices", speech.active());
        features.put("practice", practice.available());
        features.put("teamApplications", applications.shown(userId));
        return new World(limits, features, settings.getStrings("texts.reports"),
                callsigns.schemes().stream().map(s -> new SchemeName(s.key(), s.name())).toList(),
                shared.majorTemplates(), events.of(userId), news.banners(userId), popups.open(userId),
                settings.getInstant("system.maintenanceAt"), update.since(), settings.getInstant("updates.plannedAt"), news.latest().orElse(null), tickets.unread(userId),
                ranks.all(), settings.getBoolean("feature.staffTags") ? ranks.staff() : List.of(), rewards.of(userId), practice.all(), creators.isCreator(userId), schools.open(), holidays.phases(),
                settings.getBoolean("feature.videoWindow") ? video.current().map(WindowVideo.Video::id).orElse(null) : null, offer(userId));
    }

    private DiscordOffers.Offer offer(long userId) {
        DiscordOffers offers = discord.getIfAvailable();
        return offers == null ? null : offers.of(userId);
    }
}
