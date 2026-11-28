package com.razlom.run;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.razlom.Razlom;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Пассивный серверный журнал. Время хранится в тиках, чтобы длинный кадр сервера не менял метрику. */
public final class RunTelemetry {
    private static final Gson JSON = new GsonBuilder().setPrettyPrinting().serializeNulls().create();
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("uuuu-MM-dd_HHmmss_SSS").withZone(ZoneOffset.UTC);
    private final Run run;
    private final Instant startedAt = Instant.now();
    private final List<Room> rooms = new ArrayList<>();
    private Room current;
    private String mode = "normal";
    private String hazard;
    private String causeOfDeath;
    private String outcome;
    private Path file;
    private boolean boonMenu;

    private static final class Room {
        final int number;
        final String layout;
        final String modifier;
        final double entryHealth;
        final double maxHealth;
        double endHealth;
        boolean cleared;
        int combatTicks, outsideRangeTicks, waitingTicks, boonMenuTicks, exitWaitTicks, exitMenuTicks;
        int longestOffensePauseTicks, offensePauseTicks;
        int kills, environmentKills;
        double damageDealt, damageTaken;
        final List<EliteSpawn> elites = new ArrayList<>();
        final Map<String, Double> damageBySource = new TreeMap<>();
        final Map<Integer, Map<String, Integer>> playerUsesByWave = new TreeMap<>();
        final Map<Integer, Map<String, Integer>> environmentTriggersByWave = new TreeMap<>();

        Room(int number, String layout, String modifier, ServerPlayer player) {
            this.number = number;
            this.layout = layout;
            this.modifier = modifier;
            entryHealth = endHealth = player.getHealth();
            maxHealth = player.getMaxHealth();
        }

        int encounterTicks() { return combatTicks + outsideRangeTicks + waitingTicks + boonMenuTicks; }

        RoomReport report() {
            int time = encounterTicks();
            return new RoomReport(number, layout, modifier, cleared, time, combatTicks, outsideRangeTicks, waitingTicks,
                    boonMenuTicks, exitWaitTicks, exitMenuTicks, longestOffensePauseTicks, kills, environmentKills,
                    damageDealt, damageTaken, entryHealth, endHealth, ratio(combatTicks, time), ratio(damageTaken, maxHealth),
                    ratio(Math.max(0, entryHealth - endHealth), maxHealth), ratio(damageDealt * 20, combatTicks),
                    damageBySource, playerUsesByWave, environmentTriggersByWave, List.copyOf(elites));
        }
    }

    public record EliteSpawn(int wave, String enemy, List<String> affixes) {}

    public record RoomReport(int number, String layout, String modifier, boolean cleared, int encounterTicks,
            int combatTicks, int outsideRangeTicks, int waitingTicks, int boonMenuTicks, int exitWaitTicks,
            int exitMenuTicks, int longestOffensePauseTicks, int kills, int environmentKills, double damageDealt,
            double damageTaken, double entryHealth, double endHealth, double combatFraction, double damageTakenFractionOfMax,
            double netHealthLossFractionOfMax, double damagePerCombatSecond, Map<String, Double> damageBySource,
            Map<Integer, Map<String, Integer>> playerUsesByWave, Map<Integer, Map<String, Integer>> environmentTriggersByWave, List<EliteSpawn> elites) {}

    public record Report(int schemaVersion, String runId, String startedAtUtc, String mode, String outcome,
            String causeOfDeath, int deathRoom, int roomsCleared, int sampledTicks, int combatTicks, int boonMenuTicks,
            double combatFraction, double menuFraction, int kills, int environmentKills, double environmentKillFraction,
            List<RoomReport> rooms) {}

    RunTelemetry(Run run) { this.run = run; }

    void begin(ServerPlayer player) {
        boonMenu = false;
        current = new Room(run.stats().rooms, run.layout().id(), run.modifier() == null ? "" : run.modifier().key, player);
        rooms.add(current);
    }

    void markDebug() { mode = "debug"; }
    public void markGameTest() { mode = "gametest"; }

    void sample(ServerPlayer player) {
        if (current == null) return;
        current.endHealth = player.getHealth();
        if (current.cleared) {
            current.exitWaitTicks++;
            if (boonMenu) current.exitMenuTicks++;
            return;
        }
        if (boonMenu) {
            current.boonMenuTicks++;
            return;
        }
        boolean alive = false;
        boolean nearby = false;
        for (var enemy : run.waves().aliveEntities()) {
            if (!enemy.isAlive()) continue;
            alive = true;
            if (enemy.distanceToSqr(player) <= 64) {
                nearby = true;
                break;
            }
        }
        if (nearby) current.combatTicks++;
        else if (alive) current.outsideRangeTicks++;
        else current.waitingTicks++;
        current.longestOffensePauseTicks = Math.max(current.longestOffensePauseTicks, ++current.offensePauseTicks);
    }

    void cleared() {
        if (current != null) current.cleared = true;
    }

    void setBoonMenu(boolean open) { boonMenu = open; }

    public void outgoing(double amount, boolean killed, boolean environment) {
        if (current == null || current.cleared || amount <= 0) return;
        current.damageDealt += amount;
        current.offensePauseTicks = 0;
        if (killed) {
            current.kills++;
            if (environment) current.environmentKills++;
        }
    }

    private String source(DamageSource source) {
        String type = source.typeHolder().unwrapKey().map(key -> key.location().toString()).orElse(source.getMsgId());
        if (hazard != null) return "hazard:" + hazard + "/" + type;
        var attacker = source.getEntity();
        return attacker == null ? type : BuiltInRegistries.ENTITY_TYPE.getKey(attacker.getType()) + "/" + type;
    }

    void incoming(DamageSource source, float amount, ServerPlayer player) {
        if (current == null || amount <= 0) return;
        current.endHealth = player.getHealth();
        current.damageTaken += amount;
        current.damageBySource.merge(source(source), (double) amount, Double::sum);
    }

    void death(DamageSource source) { causeOfDeath = source(source); }

    void hazardDamage(String name, Runnable attack) {
        hazardDamage(name, () -> { attack.run(); return false; });
    }

    boolean hazardDamage(String name, java.util.function.BooleanSupplier attack) {
        String old = hazard;
        hazard = name;
        try {
            return attack.getAsBoolean();
        } finally {
            hazard = old;
        }
    }

    void elite(net.minecraft.world.entity.Mob mob, int mask) {
        if (current == null) return;
        var affixes = com.razlom.entity.EliteAffixes.fromMask(mask).stream()
                .map(com.razlom.entity.EliteAffixes.Affix::key).toList();
        current.elites.add(new EliteSpawn(run.waves().wave() + 1,
                BuiltInRegistries.ENTITY_TYPE.getKey(mob.getType()).toString(), affixes));
    }

    void environment(String kind, boolean playerActivated) {
        if (current == null || current.cleared) return;
        var byWave = playerActivated ? current.playerUsesByWave : current.environmentTriggersByWave;
        byWave.computeIfAbsent(run.waves().wave() + 1, wave -> new TreeMap<>()).merge(kind, 1, Integer::sum);
    }

    private static double ratio(double numerator, double denominator) {
        return denominator == 0 ? 0 : numerator / denominator;
    }

    public Report report() {
        int encounter = 0, sampled = 0, combat = 0, menu = 0, cleared = 0, kills = 0, environmentKills = 0;
        for (Room room : rooms) {
            encounter += room.encounterTicks();
            sampled += room.encounterTicks() + room.exitWaitTicks;
            combat += room.combatTicks;
            menu += room.boonMenuTicks + room.exitMenuTicks;
            if (room.cleared) cleared++;
            kills += room.kills;
            environmentKills += room.environmentKills;
        }
        return new Report(1, Long.toUnsignedString(run.id()), startedAt.toString(), mode, outcome, causeOfDeath,
                "death".equals(outcome) && current != null ? current.number : 0, cleared, sampled, combat, menu,
                ratio(combat, encounter), ratio(menu, sampled), kills, environmentKills, ratio(environmentKills, kills),
                rooms.stream().map(Room::report).toList());
    }

    void finish(RunManager.EndReason reason, boolean fake) {
        outcome = reason.name().toLowerCase(java.util.Locale.ROOT);
        if (fake && !"gametest".equals(mode)) return;
        var directory = run.level().getServer().getServerDirectory().resolve("logs/razlom-telemetry");
        var path = directory.resolve(STAMP.format(startedAt) + "-" + Long.toUnsignedString(run.id()) + ".json");
        try {
            Files.createDirectories(directory);
            Path temporary = path.resolveSibling(path.getFileName() + ".tmp");
            Files.writeString(temporary, JSON.toJson(report()) + "\n");
            Files.move(temporary, path, StandardCopyOption.REPLACE_EXISTING);
            file = path;
        } catch (IOException e) {
            Razlom.LOG.warn("Razlom: cannot write run telemetry to {}", path, e);
        }
    }

    record Summary(Component text, Path file) {}

    Path file() { return file; }
    Summary snapshot() { return new Summary(summary(), file); }

    Component summary() {
        Report report = report();
        return Component.translatable("razlom.stats.summary", report.roomsCleared(), seconds(report.sampledTicks()),
                percent(report.combatFraction()), seconds(report.boonMenuTicks()), report.kills(), report.environmentKills());
    }

    static String seconds(int ticks) { return String.format(java.util.Locale.ROOT, "%.1f", ticks / 20.0); }
    static int percent(double fraction) { return (int) Math.round(fraction * 100); }
}
