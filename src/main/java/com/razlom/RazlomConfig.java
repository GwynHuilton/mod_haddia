package com.razlom;

import net.neoforged.neoforge.common.ModConfigSpec;

import java.util.List;

/**
 * razlom-common.toml — все числа боя, волн, наград и экономики.
 * Время в конфиге задаётся в секундах, в коде переводится в тики (20 тиков = 1 с).
 */
public final class RazlomConfig {
    public static final List<String> DEFAULT_WAVES = List.of("imp=5", "imp=4,founder=1,mage=1", "imp=4,founder=2,mage=2");
    public static final java.util.Set<String> ENEMY_KEYS = java.util.Set.of("imp", "founder", "elite_founder", "volley_archer", "mage", "archer", "slag_grabber", "grave_warden", "grave_ringer", "name_keeper", "frost_archer", "chain_hunter", "elite_chain_hunter", "ember_acolyte",
            "slag_droplet", "furnace_hound", "urn_bearer", "niche_keeper");
    public static final ModConfigSpec SPEC;

    // general
    public static final ModConfigSpec.BooleanValue UNLOCK_ALL;
    public static final ModConfigSpec.IntValue GRID_STEP;
    public static final ModConfigSpec.IntValue GRID_OFFSET;
    public static final ModConfigSpec.IntValue ARENA_Y;
    public static final ModConfigSpec.IntValue CLEAR_BLOCKS_PER_TICK;

    // player
    public static final ModConfigSpec.DoubleValue RUN_MAX_HEALTH;
    public static final ModConfigSpec.DoubleValue RUN_SPEED_BONUS;
    public static final ModConfigSpec.DoubleValue PING_TOLERANCE;

    // hammer
    public static final ModConfigSpec.DoubleValue HAMMER_DAMAGE;
    public static final ModConfigSpec.DoubleValue HAMMER_ARC;
    public static final ModConfigSpec.DoubleValue HAMMER_RANGE;
    public static final ModConfigSpec.DoubleValue HAMMER_WAVE_RADIUS;
    public static final ModConfigSpec.DoubleValue HAMMER_WAVE_DAMAGE;
    public static final ModConfigSpec.DoubleValue HAMMER_KNOCKBACK;
    public static final ModConfigSpec.DoubleValue HAMMER_WAVE_KNOCKBACK;
    public static final ModConfigSpec.DoubleValue HAMMER_WINDOW;
    public static final ModConfigSpec.DoubleValue HAMMER_MIN_INTERVAL;
    public static final ModConfigSpec.DoubleValue THROW_DISTANCE;
    public static final ModConfigSpec.DoubleValue THROW_SPEED;
    public static final ModConfigSpec.DoubleValue THROW_DAMAGE;
    public static final ModConfigSpec.DoubleValue THROW_COOLDOWN;

    // dash
    public static final ModConfigSpec.DoubleValue DASH_DISTANCE;
    public static final ModConfigSpec.DoubleValue DASH_DURATION;
    public static final ModConfigSpec.DoubleValue DASH_INVULN;
    public static final ModConfigSpec.IntValue DASH_CHARGES;
    public static final ModConfigSpec.DoubleValue DASH_RECHARGE;
    public static final ModConfigSpec.DoubleValue DASH_STRIKE_WINDOW;
    public static final ModConfigSpec.DoubleValue DASH_STRIKE_MULT;

    // feedback
    public static final ModConfigSpec.IntValue HITSTOP_TICKS;
    public static final ModConfigSpec.IntValue HITSTOP_FINISHER_TICKS;

    // statuses
    public static final ModConfigSpec.IntValue BURN_MAX;
    public static final ModConfigSpec.DoubleValue BURN_DURATION;
    public static final ModConfigSpec.DoubleValue BURN_DAMAGE_PER_STACK;
    public static final ModConfigSpec.IntValue CHARGE_MAX;
    public static final ModConfigSpec.DoubleValue CHARGE_DURATION;
    public static final ModConfigSpec.DoubleValue CHARGE_DAMAGE;

    // boons
    public static final ModConfigSpec.DoubleValue RARE_MULT;
    public static final ModConfigSpec.DoubleValue EPIC_MULT;
    public static final ModConfigSpec.DoubleValue BOON_DUPLICATE_CHANCE;
    public static final ModConfigSpec.IntValue COMMON_WEIGHT;
    public static final ModConfigSpec.IntValue RARE_WEIGHT;
    public static final ModConfigSpec.IntValue EPIC_WEIGHT;
    public static final ModConfigSpec.IntValue BOON_CHOICES;

    // waves
    public static final ModConfigSpec.ConfigValue<List<? extends String>> WAVES;
    public static final ModConfigSpec.DoubleValue HEAL_BETWEEN_WAVES;
    public static final ModConfigSpec.DoubleValue SPAWN_TELEGRAPH;
    public static final ModConfigSpec.DoubleValue WAVE_DELAY;
    public static final ModConfigSpec.IntValue MAX_ENEMIES;

    public static final ModConfigSpec.DoubleValue ENEMY_HEALTH_SCALE, ENEMY_DAMAGE_SCALE;
    public static final ModConfigSpec.BooleanValue HEAL_ORBS;
    public static final ModConfigSpec.DoubleValue HEAL_ORB_CHANCE, HEAL_ORB_AMOUNT;

    public static final ModConfigSpec.DoubleValue SLAG_HEALTH, SLAG_FOUNDRY_HEALTH, SLAG_SLAM_DAMAGE, SLAG_SWEEP_DAMAGE, SLAG_RANGE,
            SLAG_SLAM_ARC, SLAG_SWEEP_ARC, SLAG_SLAM_WINDUP, SLAG_SWEEP_WINDUP, SLAG_COMBO_WINDUP,
            SLAG_OVERHEAT, SLAG_CORE_MULT, SLAG_CLOSED_MULT, SLAG_SPEED, SLAG_PHASE2_SPEED, SLAG_THRESHOLD,
            SLAG_COOLDOWN, SLAG_ENCOUNTER_CHANCE;
    public static final ModConfigSpec.BooleanValue SLAG_ENCOUNTERS;

    // enemies
    public static final ModConfigSpec.DoubleValue IMP_HEALTH, IMP_DAMAGE, IMP_LEAP, IMP_COOLDOWN, IMP_WINDUP;
    public static final ModConfigSpec.DoubleValue FOUNDER_HEALTH, FOUNDER_DAMAGE, FOUNDER_RADIUS, FOUNDER_WINDUP, FOUNDER_RECOVER,
            FOUNDER_SHIELD_ARC, FOUNDER_BACKSTAB_MULT;
    public static final ModConfigSpec.DoubleValue MAGE_HEALTH, MAGE_DAMAGE, MAGE_RUNE_RADIUS, MAGE_COOLDOWN, MAGE_WINDUP,
            MAGE_KEEP_DISTANCE, MAGE_PANIC_DISTANCE, MAGE_TELEPORT_COOLDOWN;

    static {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();

        b.push("general");
        UNLOCK_ALL = b.comment("Для тестов: всё оружие и узлы Горна открыты сразу").define("unlockAll", false);
        GRID_STEP = b.comment("Шаг сетки участков забегов, блоков").defineInRange("gridStep", 512, 128, 4096);
        GRID_OFFSET = b.comment("Расстояние от хаба до первого участка, блоков").defineInRange("gridOffset", 4096, 512, 1_000_000);
        ARENA_Y = b.comment("Высота пола арен").defineInRange("arenaY", 100, 0, 250);
        CLEAR_BLOCKS_PER_TICK = b.comment("Сколько блоков стирать за тик при очистке").defineInRange("clearBlocksPerTick", 4096, 64, 65536);
        b.pop();

        b.push("player");
        RUN_MAX_HEALTH = b.comment("Здоровье в забеге (2 = одно сердце)").defineInRange("runMaxHealth", 30.0, 2, 200);
        RUN_SPEED_BONUS = b.comment("Прибавка к скорости ходьбы в забеге (0.3 = скорость бега)").defineInRange("runSpeedBonus", 0.3, 0, 2);
        PING_TOLERANCE = b.comment("Запас на пинг для окон комбо, с").defineInRange("pingTolerance", 0.1, 0, 0.5);
        b.pop();

        b.push("hammer");
        HAMMER_DAMAGE = b.defineInRange("strikeDamage", 6.0, 0, 1000);
        HAMMER_ARC = b.comment("Дуга ударов 1 и 2, градусы").defineInRange("strikeArc", 120.0, 10, 360);
        HAMMER_RANGE = b.defineInRange("strikeRange", 3.5, 0.5, 16);
        HAMMER_WAVE_RADIUS = b.defineInRange("waveRadius", 4.0, 0.5, 16);
        HAMMER_WAVE_DAMAGE = b.defineInRange("waveDamage", 10.0, 0, 1000);
        HAMMER_KNOCKBACK = b.defineInRange("strikeKnockback", 0.45, 0, 5);
        HAMMER_WAVE_KNOCKBACK = b.defineInRange("waveKnockback", 1.3, 0, 5);
        HAMMER_WINDOW = b.comment("Окно для следующего удара, с (считается от начала предыдущего)").defineInRange("comboWindow", 0.6, 0.1, 3);
        HAMMER_MIN_INTERVAL = b.comment("Минимум между ударами, с").defineInRange("minInterval", 0.4, 0.05, 3);
        THROW_DISTANCE = b.defineInRange("throwDistance", 12.0, 1, 64);
        THROW_SPEED = b.comment("Скорость броска, блоков/тик").defineInRange("throwSpeed", 1.2, 0.1, 5);
        THROW_DAMAGE = b.defineInRange("throwDamage", 8.0, 0, 1000);
        THROW_COOLDOWN = b.defineInRange("throwCooldown", 4.0, 0, 60);
        b.pop();

        b.push("dash");
        DASH_DISTANCE = b.defineInRange("distance", 5.0, 1, 20);
        DASH_DURATION = b.defineInRange("duration", 0.2, 0.05, 1);
        DASH_INVULN = b.defineInRange("invulnerability", 0.2, 0, 2);
        DASH_CHARGES = b.defineInRange("charges", 2, 1, 10);
        DASH_RECHARGE = b.comment("Время восстановления одного заряда, с").defineInRange("recharge", 1.2, 0.05, 30);
        DASH_STRIKE_WINDOW = b.comment("Окно удара с рывка после конца рывка, с").defineInRange("dashStrikeWindow", 0.3, 0, 2);
        DASH_STRIKE_MULT = b.defineInRange("dashStrikeMultiplier", 1.5, 0, 10);
        b.pop();

        b.push("feedback");
        HITSTOP_TICKS = b.defineInRange("hitStopTicks", 3, 0, 20);
        HITSTOP_FINISHER_TICKS = b.defineInRange("hitStopFinisherTicks", 5, 0, 20);
        b.pop();

        b.push("statuses");
        BURN_MAX = b.defineInRange("burnMaxStacks", 5, 1, 50);
        BURN_DURATION = b.defineInRange("burnDuration", 3.0, 0.5, 60);
        BURN_DAMAGE_PER_STACK = b.comment("Урон Ожога в секунду за стак").defineInRange("burnDamagePerStack", 1.0, 0, 100);
        CHARGE_MAX = b.defineInRange("chargeMaxStacks", 3, 1, 50);
        CHARGE_DURATION = b.defineInRange("chargeDuration", 5.0, 0.5, 60);
        CHARGE_DAMAGE = b.defineInRange("chargeLightningDamage", 8.0, 0, 1000);
        b.pop();

        b.push("boons");
        RARE_MULT = b.defineInRange("rareMultiplier", 1.3, 1, 10);
        EPIC_MULT = b.defineInRange("epicMultiplier", 1.6, 1, 10);
        BOON_DUPLICATE_CHANCE = b.comment("Шанс одного усиления уже взятого дара в предложении").defineInRange("duplicateOfferChance", 0.25, 0, 1);
        COMMON_WEIGHT = b.comment("Шансы редкости, проценты").defineInRange("commonChance", 70, 0, 100);
        RARE_WEIGHT = b.defineInRange("rareChance", 25, 0, 100);
        EPIC_WEIGHT = b.defineInRange("epicChance", 5, 0, 100);
        BOON_CHOICES = b.defineInRange("choices", 3, 1, 6);
        b.pop();

        b.push("waves");
        WAVES = b.comment("Волны арены вехи 0.1: враг=количество через запятую. Враги: imp, founder, mage, archer; количество 1..30.",
                        "Неверная строка или пустой список — используются значения по умолчанию.")
                .defineList("arenaWaves", DEFAULT_WAVES, o -> o instanceof String s && validWave(s));
        HEAL_BETWEEN_WAVES = b.defineInRange("healBetweenWaves", 4.0, 0, 100);
        SPAWN_TELEGRAPH = b.comment("Частицы перед появлением врага, с").defineInRange("spawnTelegraph", 1.0, 0, 10);
        WAVE_DELAY = b.comment("Пауза перед следующей волной, с").defineInRange("waveDelay", 1.5, 0, 30);
        MAX_ENEMIES = b.defineInRange("maxEnemiesInRoom", 10, 1, 100);
        b.pop();

        b.push("difficulty");
        ENEMY_HEALTH_SCALE = b.comment("Базовый множитель здоровья врагов забега; рост комнат добавляется сверху").defineInRange("enemyHealthScale", 1.25, 1, 5);
        ENEMY_DAMAGE_SCALE = b.defineInRange("enemyDamageScale", 1.2, 1, 5);
        b.pop();
        b.push("healingOrbs");
        HEAL_ORBS = b.comment("Сферы с убитых врагов вместо автоматического лечения между волнами").define("enabled", true);
        HEAL_ORB_CHANCE = b.defineInRange("dropChance", 0.12, 0, 1);
        HEAL_ORB_AMOUNT = b.comment("Лечение сферы, 2 = сердце").defineInRange("healAmount", 4.0, 0.1, 100);
        b.pop();

        b.push("slagGrabber");
        SLAG_HEALTH = b.defineInRange("health", 280.0, 1, 10000);
        SLAG_FOUNDRY_HEALTH = b.defineInRange("bossHallHealth", 900.0, 1, 10000);
        SLAG_SLAM_DAMAGE = b.defineInRange("slamDamage", 14.0, 0, 1000);
        SLAG_SWEEP_DAMAGE = b.defineInRange("sweepDamage", 11.0, 0, 1000);
        SLAG_RANGE = b.defineInRange("reach", 4.2, 1, 8);
        SLAG_SLAM_ARC = b.defineInRange("slamArc", 70.0, 20, 120);
        SLAG_SWEEP_ARC = b.defineInRange("sweepArc", 165.0, 90, 240);
        SLAG_SLAM_WINDUP = b.defineInRange("slamWindup", 1.05, 0.5, 5);
        SLAG_SWEEP_WINDUP = b.defineInRange("sweepWindup", 1.15, 0.5, 5);
        SLAG_COMBO_WINDUP = b.comment("Каждый второй удар комбо тоже имеет предупреждение").defineInRange("comboWindup", 0.8, 0.5, 5);
        SLAG_OVERHEAT = b.comment("Полное окно перегрева не сокращается во второй фазе").defineInRange("overheat", 2.6, 1.5, 10);
        SLAG_CORE_MULT = b.defineInRange("openCoreDamageMultiplier", 1.75, 1, 5);
        SLAG_CLOSED_MULT = b.defineInRange("closedArmorDamageMultiplier", 0.75, 0.1, 1);
        SLAG_SPEED = b.defineInRange("movementSpeed", 0.18, 0.05, 0.5);
        SLAG_PHASE2_SPEED = b.defineInRange("phaseTwoMovementSpeed", 0.25, 0.05, 0.6);
        SLAG_THRESHOLD = b.defineInRange("phaseTwoHealthFraction", 0.5, 0.1, 0.9);
        SLAG_COOLDOWN = b.defineInRange("attackCooldown", 0.8, 0.1, 5);
        SLAG_ENCOUNTERS = b.comment("Элитный финал обычной Литейной с комнаты 3, максимум один за забег").define("encountersEnabled", true);
        SLAG_ENCOUNTER_CHANCE = b.defineInRange("encounterChance", 0.35, 0, 1);
        b.pop();

        b.push("enemies");
        b.push("imp");
        IMP_HEALTH = b.defineInRange("health", 10.0, 1, 10000);
        IMP_DAMAGE = b.defineInRange("damage", 2.0, 0, 1000);
        IMP_LEAP = b.defineInRange("leapDistance", 3.0, 0.5, 16);
        IMP_COOLDOWN = b.defineInRange("cooldown", 1.4, 0.1, 60);
        IMP_WINDUP = b.defineInRange("windup", 0.4, 0.05, 10);
        b.pop();
        b.push("founder");
        FOUNDER_HEALTH = b.defineInRange("health", 40.0, 1, 10000);
        FOUNDER_DAMAGE = b.defineInRange("damage", 6.0, 0, 1000);
        FOUNDER_RADIUS = b.defineInRange("radius", 3.0, 0.5, 16);
        FOUNDER_WINDUP = b.defineInRange("windup", 0.65, 0.05, 10);
        FOUNDER_RECOVER = b.defineInRange("recover", 1.0, 0, 10);
        FOUNDER_SHIELD_ARC = b.comment("Дуга щита спереди, градусы").defineInRange("shieldArc", 90.0, 0, 360);
        FOUNDER_BACKSTAB_MULT = b.defineInRange("backstabMultiplier", 1.5, 0, 10);
        b.pop();
        b.push("mage");
        MAGE_HEALTH = b.defineInRange("health", 16.0, 1, 10000);
        MAGE_DAMAGE = b.defineInRange("damage", 4.0, 0, 1000);
        MAGE_RUNE_RADIUS = b.defineInRange("runeRadius", 1.5, 0.5, 8);
        MAGE_COOLDOWN = b.defineInRange("cooldown", 2.8, 0.1, 60);
        MAGE_WINDUP = b.defineInRange("windup", 1.0, 0.05, 10);
        MAGE_KEEP_DISTANCE = b.defineInRange("keepDistance", 8.0, 1, 32);
        MAGE_PANIC_DISTANCE = b.defineInRange("panicDistance", 3.0, 0.5, 16);
        MAGE_TELEPORT_COOLDOWN = b.defineInRange("teleportCooldown", 5.0, 0, 60);
        b.pop();
        b.pop();

        SPEC = b.build();
    }


    /** Старые стандартные значения переходят на баланс 0.1.34, пользовательские настройки сохраняются. */
    public static double balance(ModConfigSpec.DoubleValue config, double previousDefault) {
        double value = config.get();
        return value == previousDefault ? config.getDefault() : value;
    }

    /** Строка волны: "враг=число[,враг=число…]", враги из ENEMY_KEYS, число 1..30. */
    public static boolean validWave(String line) {
        if (line == null || line.isBlank()) return false;
        for (String part : line.split(",", -1)) {
            String[] kv = part.trim().split("=", -1);
            if (kv.length != 2 || !ENEMY_KEYS.contains(kv[0].trim())) return false;
            try {
                int n = Integer.parseInt(kv[1].trim());
                if (n < 1 || n > 30) return false;
            } catch (NumberFormatException e) {
                return false;
            }
        }
        return true;
    }

    /** Волны из конфига; при пустом или неверном списке — по умолчанию. */
    public static List<String> waves() {
        List<? extends String> w = WAVES.get();
        if (w.isEmpty() || !w.stream().allMatch(RazlomConfig::validWave)) {
            com.razlom.Razlom.LOG.warn("Razlom: invalid arenaWaves in config, using defaults");
            return DEFAULT_WAVES;
        }
        return List.copyOf(w);
    }

    public static int ticks(ModConfigSpec.DoubleValue seconds) {
        return Math.max(0, (int) Math.round(seconds.get() * 20.0));
    }

    public static float f(ModConfigSpec.DoubleValue v) {
        return v.get().floatValue();
    }

    private RazlomConfig() {}
}
