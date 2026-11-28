package com.razlom.run;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Цены в половинах единицы, чтобы элита ×2,5 не теряла точность. */
public final class ThreatBudget {
    private ThreatBudget() {}

    public static int target(int room, boolean inferno) {
        int budget = 2 * (10 + 6 * room);
        return inferno ? (int) Math.round(budget * Run.INFERNO_BUDGET) : budget;
    }

    /** При прямом отладочном входе используется бюджет обычного места комнаты на маршруте. */
    static int debugEntryTier(RoomLayout layout) {
        return switch (layout.id()) {
            case "razlom:foundry", "razlom:foundry_reverse" -> 2;
            case "razlom:bone_gallery", "razlom:columbarium", "razlom:foundry_yard" -> 3;
            case "razlom:inferno", SlagBridge.ID -> 4;
            default -> 1;
        };
    }

    public static int price(String enemy) {
        return switch (enemy) {
            case "imp", "slag_droplet" -> 2;
            case "archer", "mage", "ember_acolyte", "urn_bearer" -> 4;
            case "volley_archer", "founder", "chain_hunter", "furnace_hound" -> 6;
            case "grave_ringer", "niche_keeper" -> 8;
            case "frost_archer" -> 10;
            case "elite_founder", "elite_chain_hunter", "grave_warden" -> 17;
            case "slag_grabber", "name_keeper" -> 0;
            default -> throw new IllegalArgumentException("Неизвестная цена врага: " + enemy);
        };
    }

    private enum Role { SWARM, RANGED, HEAVY, FLANKER, SUMMONER, SAPPER, BOSS }

    private static Role role(String enemy) {
        return switch (enemy) {
            case "imp", "slag_droplet" -> Role.SWARM;
            case "archer", "mage", "ember_acolyte", "volley_archer", "frost_archer" -> Role.RANGED;
            case "founder", "elite_founder", "grave_warden" -> Role.HEAVY;
            case "chain_hunter", "elite_chain_hunter", "furnace_hound" -> Role.FLANKER;
            case "grave_ringer", "niche_keeper" -> Role.SUMMONER;
            case "urn_bearer" -> Role.SAPPER;
            default -> Role.BOSS;
        };
    }

    static long roleCount(Map<String, Integer> wave) {
        return wave.keySet().stream().map(ThreatBudget::role).distinct().count();
    }

    private static boolean newRole(String enemy) {
        return switch (enemy) {
            case "slag_droplet", "furnace_hound", "urn_bearer", "niche_keeper" -> true;
            default -> false;
        };
    }

    static boolean boss(Map<String, Integer> wave) {
        return wave.containsKey("slag_grabber") || wave.containsKey("name_keeper");
    }

    public static int cost(Map<String, Integer> wave) {
        return wave.entrySet().stream().mapToInt(e -> price(e.getKey()) * e.getValue()).sum();
    }

    private static int count(Map<String, Integer> wave) {
        return wave.values().stream().mapToInt(Integer::intValue).sum();
    }

    /** Боссы имеют отдельный бюджет. Для обычных волн приоритет у разных ролей и состава раскладки. */
    static List<Map<String, Integer>> fit(List<Map<String, Integer>> original, int target) {
        List<Map<String, Integer>> waves = new ArrayList<>();
        for (var wave : original) {
            var copy = new LinkedHashMap<String, Integer>();
            wave.keySet().stream().sorted().forEach(enemy -> copy.put(enemy, wave.get(enemy)));
            waves.add(copy);
        }
        var regular = waves.stream().filter(wave -> !boss(wave)).toList();
        int spent = regular.stream().mapToInt(ThreatBudget::cost).sum();
        while (spent > target) {
            var largerWave = regular.stream().filter(wave -> removable(wave) != null)
                    .min(Comparator.<Map<String, Integer>>comparingInt(wave -> removalPriority(wave, removable(wave)))
                            .thenComparing(Comparator.comparingInt(ThreatBudget::cost).reversed())).orElse(null);
            if (largerWave == null) break;
            String enemy = removable(largerWave);
            largerWave.compute(enemy, (key, amount) -> amount == 1 ? null : amount - 1);
            spent -= price(enemy);
        }
        while (spent < target) {
            int remaining = target - spent;
            Map<String, Integer> wave = null;
            String reinforcement = null;
            int slots = regular.stream().mapToInt(group -> RoomExtra.MAX_WAVE - count(group)).sum();
            if (slots <= 0) break;
            int desiredPrice = Math.max(2, (remaining + slots - 1) / slots);
            for (var candidate : regular) {
                if (count(candidate) >= RoomExtra.MAX_WAVE) continue;
                String enemy = candidate.keySet().stream()
                        .filter(key -> price(key) < 10 && price(key) <= remaining)
                        .min(Comparator.<String>comparingInt(key -> role(key) == Role.SUMMONER || role(key) == Role.SAPPER ? 1 : 0)
                                .thenComparingInt(key -> Math.abs(price(key) - desiredPrice))).orElse(null);
                if (enemy != null && (wave == null || cost(candidate) < cost(wave))) {
                    wave = candidate;
                    reinforcement = enemy;
                }
            }
            if (wave == null) break;
            wave.merge(reinforcement, 1, Integer::sum);
            spent += price(reinforcement);
        }
        return waves;
    }

    private static int removalPriority(Map<String, Integer> wave, String enemy) {
        if (wave.get(enemy) > 1) return 0;
        if (newRole(enemy) || price(enemy) >= 8) return 2;
        return 1;
    }

    private static String removable(Map<String, Integer> wave) {
        long roles = roleCount(wave);
        return wave.keySet().stream().filter(enemy -> wave.get(enemy) > 1 || roles > 2
                        || wave.keySet().stream().anyMatch(other -> !other.equals(enemy) && role(other) == role(enemy)))
                .min(Comparator.<String>comparingInt(enemy -> removalPriority(wave, enemy))
                        .thenComparing(Comparator.comparingInt(ThreatBudget::price).reversed()))
                .orElse(null);
    }
}
