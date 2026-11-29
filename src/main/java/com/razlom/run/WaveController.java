package com.razlom.run;

import com.razlom.RazlomConfig;
import com.razlom.entity.RiftEnemy;
import com.razlom.entity.EliteAffixes;
import com.razlom.net.Messages;
import com.razlom.registry.ModRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.HashSet;
import java.util.Map;
import java.util.UUID;

/**
 * Волны комнаты. Не зависит от игрока — используется и забегом, и автотестами.
 * Входящие группы предупреждают телеграфом. Враги предыдущей волны остаются в общем лимите поля.
 */
public final class WaveController {
    public enum State { IDLE, TELEGRAPH, FIGHT, CLEARED, DONE }

    public interface Host {
        ServerLevel level();
        long runId();
        List<Vec3> spawnPoints();
        /** Точки спавна для шаблона волны и типа врага (ROOMS_DESIGN, раздел 4). */
        default List<Vec3> spawnPoints(String pattern, String enemy) {
            return spawnPoints();
        }
        void fx(Messages.Fx fx);
        void onWaveCleared(int wave, boolean last);
        /** Участок готов: сущности в нём видны поиску. Пока нет — пропавших врагов не считаем убитыми. */
        default boolean areaReady() {
            return true;
        }
        default double enemyHealthMultiplier() { return 1; }
        default double enemyHealthMultiplier(Mob mob) { return enemyHealthMultiplier(); }
        default int overlapAt() { return -1; }
        default int fieldLimit() { return RazlomConfig.MAX_ENEMIES.get(); }
        default boolean pendingImpact() { return false; }
        default boolean allowSupportAt(Vec3 point) { return true; }
        default Vec3 spawnFocus() { return null; }
        default void recordElite(Mob mob, int mask) {}
    }

    static final double SPAWN_GAP = 2.5;
    private static final double ELITE_GAP = 3.0;
    private static final double PLAYER_GAP = 3.5;
    private static final List<Vec3> OFFSETS = spawnOffsets();

    private record Order(EntityType<? extends Mob> type, List<Vec3> anchors, int affixes, boolean elite, boolean boss) {
        double gap() { return elite || boss ? ELITE_GAP : SPAWN_GAP; }
    }
    private record Pending(Order order, Vec3 pos) {}
    private record Support(EntityType<? extends Mob> type, Vec3 origin, int wave, long expiresAt) {}
    private record Slot(int wave, int index, String enemy) {}
    private final Map<Integer, Map<Integer, Integer>> elites = new LinkedHashMap<>();

    private final Host host;
    private final List<Map<String, Integer>> waves;
    private int wave = -1;
    private State state = State.IDLE;
    private int timer;
    private final Deque<Order> queue = new ArrayDeque<>();
    private final List<Pending> telegraphing = new ArrayList<>();
    private final Map<UUID, Integer> alive = new LinkedHashMap<>();
    private final Deque<Support> supports = new ArrayDeque<>();
    private final HashSet<UUID> supportIds = new HashSet<>();
    private int clearedThrough = -1;
    private boolean manual;

    private List<String> patterns = List.of();

    /** Шаблоны волн из раскладки (pincer, cover, swarm…); по индексу волны. */
    public WaveController withPatterns(List<String> patterns) {
        this.patterns = List.copyOf(patterns);
        return this;
    }

    public String pattern(int w) {
        return w >= 0 && w < patterns.size() ? patterns.get(w) : "plain";
    }

    public WaveController(Host host, List<Map<String, Integer>> waves) {
        this.host = host;
        this.waves = waves;
    }

    void planElites(int room, boolean inferno, RandomSource random) {
        int count = inferno ? 2 : switch (room) {
            case 1 -> 0;
            case 2 -> random.nextInt(3) == 0 ? 1 : 0;
            case 3, 4 -> 1;
            default -> 1 + random.nextInt(2);
        };
        if (count == 0) return;
        List<Slot> slots = new ArrayList<>();
        for (int wave = 0; wave < waves.size(); wave++) {
            if (ThreatBudget.boss(waves.get(wave))) continue;
            int index = 0;
            for (var entry : waves.get(wave).entrySet()) {
                for (int i = 0; i < entry.getValue(); i++) slots.add(new Slot(wave, index++, entry.getKey()));
            }
        }
        Collections.shuffle(slots, new java.util.Random(random.nextLong()));
        slots.sort(java.util.Comparator.comparing(slot -> !authoredElite(slot.enemy)));
        for (Slot slot : slots.subList(0, Math.min(count, slots.size()))) {
            int affixCount = inferno ? 2 + random.nextInt(2) : room <= 3 ? 1 : room == 4 ? 1 + random.nextInt(2) : 2;
            elites.computeIfAbsent(slot.wave, key -> new LinkedHashMap<>())
                    .put(slot.index, EliteAffixes.roll(random, affixCount));
        }
    }

    private static boolean authoredElite(String enemy) {
        return enemy.startsWith("elite_") || enemy.equals("grave_warden") || enemy.equals("frost_archer");
    }

    /** Разбор строк волн. Неверная строка — IllegalArgumentException (конфиг проверяет их заранее). */
    public static List<Map<String, Integer>> parseWaves(List<? extends String> lines) {
        List<Map<String, Integer>> out = new ArrayList<>();
        for (String line : lines) {
            if (!RazlomConfig.validWave(line)) throw new IllegalArgumentException("неверная волна: " + line);
            Map<String, Integer> w = new LinkedHashMap<>();
            for (String part : line.split(",")) {
                String[] kv = part.trim().split("=");
                if (kv.length == 2) w.merge(kv[0].trim(), Integer.parseInt(kv[1].trim()), Integer::sum);
            }
            out.add(w);
        }
        return out;
    }

    public static EntityType<? extends Mob> enemyType(String key) {
        return switch (key) {
            case "slag_droplet" -> ModRegistry.SLAG_DROPLET.get();
            case "furnace_hound" -> ModRegistry.FURNACE_HOUND.get();
            case "urn_bearer" -> ModRegistry.URN_BEARER.get();
            case "niche_keeper" -> ModRegistry.NICHE_KEEPER.get();
            case "imp" -> ModRegistry.COAL_IMP.get();
            case "founder" -> ModRegistry.FOUNDER.get();
            case "elite_founder" -> ModRegistry.ELITE_FOUNDER.get();
            case "volley_archer" -> ModRegistry.VOLLEY_ARCHER.get();
            case "mage" -> ModRegistry.SPARK_MAGE.get();
            case "archer" -> ModRegistry.SOUL_ARCHER.get();
            case "chain_hunter" -> ModRegistry.CHAIN_HUNTER.get();
            case "elite_chain_hunter" -> ModRegistry.ELITE_CHAIN_HUNTER.get();
            case "ember_acolyte" -> ModRegistry.EMBER_ACOLYTE.get();
            case "grave_warden" -> ModRegistry.GRAVE_WARDEN.get();
            case "grave_ringer" -> ModRegistry.GRAVE_RINGER.get();
            case "name_keeper" -> ModRegistry.NAME_KEEPER.get();
            case "frost_archer" -> ModRegistry.FROST_ARCHER.get();
            case "slag_grabber" -> ModRegistry.SLAG_GRABBER.get();
            default -> throw new IllegalArgumentException("неизвестный враг " + key);
        };
    }

    public State state() { return state; }
    public int wave() { return wave; }
    public int waveCount() { return waves.size(); }
    public int plannedCount(int index) { return waves.get(index).values().stream().mapToInt(Integer::intValue).sum(); }
    public int threatCost() { return waves.stream().filter(wave -> !ThreatBudget.boss(wave)).mapToInt(ThreatBudget::cost).sum(); }
    public int aliveCount() { return alive.size() + queue.size() + telegraphing.size() + supports.size(); }
    public boolean isLastWave() { return wave >= waves.size() - 1; }
    /** Волна в бою и все её враги уже на поле (очередь и телеграфы пусты). */
    public boolean encounterActive() { return state == State.FIGHT || state == State.TELEGRAPH && wave > 0; }

    boolean hasCurrentWaveEnemies() { return alive.containsValue(wave); }

    public boolean fighting() { return state == State.FIGHT && queue.isEmpty() && telegraphing.isEmpty(); }

    /** Ручной режим для отладки отдельной волны. */
    public void startNextWave(int delayTicks) {
        manual = true;
        clearedThrough = Math.max(clearedThrough, wave);
        if (!isLastWave()) schedule(delayTicks);
    }

    void startEncounter() {
        if (wave < 0 && !waves.isEmpty()) schedule(0);
    }

    /** Дополнительный боец испытания занимает обычный слот и получает обычный телеграф. */
    void queuePressureEnemy(String enemy, int limit) {
        if (state != State.FIGHT || aliveCount() >= Math.min(limit, host.fieldLimit())) return;
        var anchors = new ArrayList<>(host.spawnPoints());
        if (anchors.isEmpty()) return;
        Collections.shuffle(anchors, new java.util.Random(host.level().getRandom().nextLong()));
        queue.addLast(new Order(enemyType(enemy), List.copyOf(anchors), 0, false, false));
    }

    void endSurvivalWave() {
        aliveEntities().forEach(Entity::discard);
        alive.clear();
        queue.clear();
        telegraphing.clear();
        supports.clear();
        supportIds.clear();
    }

    private void schedule(int delayTicks) {
        wave++;
        RandomSource rnd = host.level().getRandom();
        queue.clear();
        String pattern = pattern(wave);
        var affixes = elites.getOrDefault(wave, Map.of());
        int slot = 0;
        for (var entry : waves.get(wave).entrySet()) {
            String enemy = entry.getKey();
            boolean boss = enemy.equals("slag_grabber") || enemy.equals("name_keeper");
            var points = new ArrayList<>(host.spawnPoints(pattern, enemy));
            if (points.isEmpty()) points.addAll(host.spawnPoints());
            if (!boss) Collections.shuffle(points, new java.util.Random(rnd.nextLong()));
            boolean pincer = "bridge_pincer".equals(pattern);
            var north = pincer ? host.spawnPoints("bridge_north", enemy) : List.<Vec3>of();
            var south = pincer ? host.spawnPoints("bridge_south", enemy) : List.<Vec3>of();
            for (int n = 0; n < entry.getValue(); n++) {
                int mask = affixes.getOrDefault(slot++, 0);
                var end = "mage".equals(enemy) || n % 2 == 0 ? north : south;
                var anchors = pincer && !end.isEmpty() ? end : points;
                queue.addLast(new Order(enemyType(enemy), List.copyOf(anchors), mask, mask != 0 || authoredElite(enemy), boss));
            }
        }
        state = State.TELEGRAPH;
        timer = delayTicks;
        telegraphing.clear();
    }

    private Vec3 chooseSpot(Order order, Vec3 focus, List<LivingEntity> blockers) {
        for (Vec3 anchor : order.anchors) {
            if (focus != null && !order.boss) {
                Vec3 toward = focus.subtract(anchor).multiply(1, 0, 1);
                if (toward.lengthSqr() > 100) {
                    Vec3 staged = anchor.add(toward.normalize().scale(2));
                    if (available(order, staged, blockers)) return staged;
                }
            }
            if (available(order, anchor, blockers)) return anchor;
        }
        List<Vec3> anchors = order.anchors;
        // Один вход может принять несколько бойцов. Разводим их по соседним клеткам, сохраняя сторону.
        for (Vec3 offset : OFFSETS) {
            if (order.boss && offset.lengthSqr() > 16) break;
            for (Vec3 anchor : anchors) {
                Vec3 point = anchor.add(offset);
                if (available(order, point, blockers)) return point;
            }
        }
        if (order.boss) return emergencySpawn(order, blockers);
        var fallback = host.spawnPoints();
        for (Vec3 anchor : fallback) {
            if (available(order, anchor, blockers)) return anchor;
        }
        for (Vec3 offset : OFFSETS) {
            for (Vec3 anchor : fallback) {
                Vec3 point = anchor.add(offset);
                if (available(order, point, blockers)) return point;
            }
        }
        return emergencySpawn(order, blockers);
    }

    // Если последние враги не могут выйти из штатных точек, ищем ближайшую безопасную клетку комнаты.
    private Vec3 emergencySpawn(Order order, List<LivingEntity> blockers) {
        if (!alive.isEmpty() || order.anchors.isEmpty() || !(host instanceof Run run)) return null;
        Vec3 origin = order.anchors.getFirst();
        var bounds = run.arenaInner();
        double distance = Double.POSITIVE_INFINITY;
        Vec3 best = null;
        for (int x = (int) bounds.minX; x < bounds.maxX; x++) {
            for (int z = (int) bounds.minZ; z < bounds.maxZ; z++) {
                var point = new Vec3(x + 0.5, origin.y, z + 0.5);
                double candidate = origin.distanceToSqr(point);
                if (candidate < distance && available(order, point, blockers)) {
                    distance = candidate;
                    best = point;
                }
            }
        }
        return best;
    }

    private boolean available(Order order, Vec3 point, List<LivingEntity> blockers) {
        return separate(point, order.gap()) && clearSpot(order.type, point, order.gap(), blockers);
    }

    private boolean separate(Vec3 point, double gap) {
        return telegraphing.stream().noneMatch(pending -> tooClose(point, pending.pos, Math.max(gap, pending.order.gap())));
    }

    private static List<Vec3> spawnOffsets() {
        List<Vec3> offsets = new ArrayList<>();
        for (int x = -8; x <= 8; x++) for (int z = -8; z <= 8; z++) {
            int r2 = x * x + z * z;
            if (r2 >= 7 && r2 <= 64) offsets.add(new Vec3(x, 0, z));
        }
        offsets.sort(Comparator.comparingDouble(Vec3::lengthSqr));
        return List.copyOf(offsets);
    }

    private boolean clearSpot(EntityType<? extends Mob> type, Vec3 point, double gap, List<LivingEntity> blockers) {
        if (!host.allowSupportAt(point)) return false;
        Vec3 focus = host.spawnFocus();
        if (focus != null && tooClose(point, focus, PLAYER_GAP)) return false;
        var level = host.level();
        var feet = BlockPos.containing(point);
        var floor = feet.below();
        if (!level.isPositionEntityTicking(feet) || !level.getBlockState(floor).isFaceSturdy(level, floor, Direction.UP)) return false;
        var box = type.getDimensions().makeBoundingBox(point);
        if (level.getBlockCollisions(null, box).iterator().hasNext()) return false;
        for (LivingEntity entity : blockers) {
            double clearance = Math.max(gap, type.getWidth() / 2 + entity.getBbWidth() / 2 + 0.6);
            if (eliteBlocker(entity)) clearance = Math.max(clearance, ELITE_GAP);
            if (entity instanceof net.minecraft.world.entity.player.Player) clearance = Math.max(clearance, PLAYER_GAP);
            if (tooClose(point, entity.position(), clearance) || box.intersects(entity.getBoundingBox())) return false;
        }
        return true;
    }

    private static boolean eliteBlocker(LivingEntity entity) {
        if (entity instanceof RiftEnemy enemy && enemy.core().eliteAffixes() != 0) return true;
        EntityType<?> type = entity.getType();
        return type == ModRegistry.ELITE_FOUNDER.get() || type == ModRegistry.ELITE_CHAIN_HUNTER.get()
                || type == ModRegistry.GRAVE_WARDEN.get() || type == ModRegistry.FROST_ARCHER.get()
                || type == ModRegistry.SLAG_GRABBER.get() || type == ModRegistry.NAME_KEEPER.get();
    }

    private static boolean tooClose(Vec3 first, Vec3 second, double gap) {
        double x = first.x - second.x, z = first.z - second.z;
        return Math.abs(first.y - second.y) < 2.5 && x * x + z * z < gap * gap - 1.0e-6;
    }

    private List<LivingEntity> blockers() {
        if (host instanceof Run run) return host.level().getEntitiesOfClass(LivingEntity.class, run.arenaInner().inflate(2),
                entity -> entity.isAlive() && !entity.isSpectator());
        var entities = new ArrayList<LivingEntity>();
        for (Entity entity : aliveEntities()) if (entity instanceof LivingEntity mob) entities.add(mob);
        return entities;
    }

    public void tick() {
        if (state == State.IDLE || state == State.CLEARED || state == State.DONE || !host.areaReady()) return;
        alive.keySet().removeIf(id -> {
            Entity entity = host.level().getEntity(id);
            return entity == null || !entity.isAlive();
        });
        tickSupports();
        if (state == State.TELEGRAPH) {
            if (timer > 0) { timer--; return; }
            if (beginTelegraphs()) state = State.FIGHT;
            return;
        }
        if (!telegraphing.isEmpty()) {
            if (--timer <= 0) spawnTelegraphed();
        } else if (!queue.isEmpty() && alive.size() < host.fieldLimit()) {
            beginTelegraphs();
        }
        if (!telegraphing.isEmpty() || !queue.isEmpty() || !supports.isEmpty() || host.pendingImpact()) return;

        int oldest = alive.values().stream().mapToInt(Integer::intValue).min().orElse(wave + 1);
        while (clearedThrough < wave && clearedThrough + 1 < oldest) {
            int cleared = ++clearedThrough;
            boolean last = cleared == waves.size() - 1;
            if (last) state = State.DONE;
            host.onWaveCleared(cleared, last);
        }
        if (state == State.DONE) return;
        int overlap = manual ? -1 : host.overlapAt();
        if (!isLastWave() && overlap >= 0 && oldest >= wave
                && alive.size() <= overlap
                && (alive.isEmpty() || !ThreatBudget.boss(waves.get(wave)) && !ThreatBudget.boss(waves.get(wave + 1)))) {
            schedule(0);
        } else if (alive.isEmpty()) {
            state = State.CLEARED;
        }
    }

    /** Подкрепление учитывается в той же волне и в общем лимите поля. */
    public void reinforce(Mob source, EntityType<? extends Mob> type, Vec3 origin, int count) {
        Integer parentWave = alive.get(source.getUUID());
        if (!encounterActive() || parentWave == null) return;
        int available = 6 - supportIds.size() - supports.size();
        long expiresAt = host.level().getGameTime() + 50;
        for (int i = 0; i < Math.min(count, available); i++) {
            supports.add(new Support(type, origin, parentWave, expiresAt));
        }
    }

    private void tickSupports() {
        supportIds.retainAll(alive.keySet());
        long now = host.level().getGameTime();
        supports.removeIf(support -> support.expiresAt <= now);
        int available = host.fieldLimit() - alive.size() - telegraphing.size();
        for (var it = supports.iterator(); available > 0 && it.hasNext(); ) {
            Support support = it.next();
            Mob mob = support.type.create(host.level());
            if (mob != null && placeSupport(mob, support)) {
                it.remove();
                available--;
            }
        }
    }

    private boolean placeSupport(Mob mob, Support support) {
        var level = host.level();
        var origin = BlockPos.containing(support.origin);
        double floorY = host instanceof Run run ? run.arenaCenter().y : support.origin.y;
        var blockers = blockers();
        for (int distance = 2; distance <= 4; distance++) {
            for (Direction direction : Direction.Plane.HORIZONTAL) {
                var block = origin.relative(direction, distance);
                Vec3 point = new Vec3(block.getX() + 0.5, floorY, block.getZ() + 0.5);
                if (!separate(point, SPAWN_GAP) || !clearSpot(support.type, point, SPAWN_GAP, blockers)) continue;
                mob.setPos(point.x, point.y, point.z);
                if (mob instanceof RiftEnemy enemy) {
                    enemy.core().runId = host.runId();
                    enemy.applyConfigStats();
                }
                mob.getPersistentData().putLong("RazlomRun", host.runId());
                mob.getPersistentData().putBoolean("RazlomTactical", true);
                mob.getPersistentData().putBoolean("RazlomSupport", true);
                if (!level.addFreshEntity(mob)) return false;
                alive.put(mob.getUUID(), support.wave);
                supportIds.add(mob.getUUID());
                host.fx(Messages.Fx.at(Messages.FX_SPAWN, point.x, point.y, point.z, 8));
                return true;
            }
        }
        return false;
    }

    private boolean beginTelegraphs() {
        int room = host.fieldLimit() - alive.size();
        if (room <= 0 || queue.isEmpty()) return false;
        Vec3 focus = manual ? null : host.spawnFocus();
        var blockers = blockers();
        int warning = Math.min(60, (int) Math.ceil(RazlomConfig.ticks(RazlomConfig.SPAWN_TELEGRAPH) * 0.65));
        int attempts = queue.size();
        while (room > 0 && attempts-- > 0) {
            Order order = queue.removeFirst();
            Vec3 point = chooseSpot(order, focus, blockers);
            if (point == null) {
                queue.addLast(order);
                continue;
            }
            room--;
            telegraphing.add(new Pending(order, point));
            host.fx(Messages.Fx.at(Messages.FX_SPAWN, point.x, point.y, point.z, warning));
        }
        if (telegraphing.isEmpty()) return false;
        timer = warning;
        if (timer <= 0) spawnTelegraphed();
        return true;
    }

    private void spawnTelegraphed() {
        var blockers = blockers();
        for (Pending p : telegraphing) {
            if (!clearSpot(p.order.type, p.pos, p.order.gap(), blockers)) {
                // Занятую после телеграфа клетку не используем: новый вход получит своё предупреждение.
                queue.addLast(p.order);
                continue;
            }
            Mob mob = p.order.type.create(host.level());
            if (mob == null) continue;
            mob.moveTo(p.pos.x, p.pos.y, p.pos.z, host.level().getRandom().nextFloat() * 360f, 0);
            if (mob instanceof RiftEnemy enemy) {
                enemy.core().runId = host.runId();
                enemy.applyConfigStats();
                EliteAffixes.equip(mob, enemy.core(), p.order.affixes);
            }
            var hp = mob.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH);
            double multiplier = host.enemyHealthMultiplier(mob);
            if (hp != null && multiplier != 1) {
                hp.setBaseValue(hp.getBaseValue() * multiplier);
                mob.setHealth(mob.getMaxHealth());
            }
            mob.getPersistentData().putLong("RazlomRun", host.runId());
            mob.getPersistentData().putBoolean("RazlomTactical", true);
            if (host.level().addFreshEntity(mob)) {
                alive.put(mob.getUUID(), wave);
                blockers.add(mob);
                if (p.order.affixes != 0) host.recordElite(mob, p.order.affixes);
            } else {
                queue.addLast(p.order);
            }
        }
        telegraphing.clear();
    }

    /** Список живых врагов волны (для тестов). */
    public List<Entity> aliveEntities() {
        List<Entity> list = new ArrayList<>();
        for (UUID id : alive.keySet()) {
            Entity e = host.level().getEntity(id);
            if (e != null && e.isAlive()) list.add(e);
        }
        return list;
    }
}
