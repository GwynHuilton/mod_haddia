package com.razlom.run;

import com.razlom.block.DecorAnchorBlock;
import com.razlom.combat.AttackShape;
import com.razlom.combat.Damage;
import com.razlom.entity.RiftEnemy;
import com.razlom.net.Messages;
import com.razlom.net.Net;
import com.razlom.registry.ModRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.HashSet;
import java.util.Set;

/**
 * Опасности комнаты (ROOMS_DESIGN, раздел 3). Общий каркас: телеграф → удар → (перезарядка).
 * Бьют и врагов, и игрока. Убийство окружением даёт +1 золото.
 * <ul>
 * <li><b>urn</b> — Погребальная урна: от удара молотом (или броска) загорается на 0,5 с, затем взрыв:
 * круг 2,5, урон врагам 6, игроку 4, отбрасывание. Одноразовая.</li>
 * <li><b>steam</b> — Паровая решётка: во время волн раз в 6 с шипит 0,7 с, затем струя пара:
 * круг 1,3, урон 3, подбрасывает. Решётки срабатывают вразнобой.</li>
 * </ul>
 */
public final class Hazards {
    public static final float URN_RADIUS = 2.5f, URN_DMG_ENEMY = 6f, URN_DMG_PLAYER = 4f;
    public static final int URN_FUSE = 10;
    public static final float STEAM_RADIUS = 1.3f, STEAM_DMG = 3f;
    public static final int STEAM_PERIOD = 120, STEAM_WARN = 14;

    private static final class Urn {
        final BlockPos block;
        int fuse = -1;
        boolean broken;
        boolean thrown;
        boolean restored;
        Urn(BlockPos b) { block = b; }
        Vec3 center() { return Vec3.atBottomCenterOf(block); }
    }

    private record PotFlight(Vec3 from, BlockPos target, long start) {}
    private record SlagPool(Vec3 point, long expiresAt) {}

    private record Vent(BlockPos block, int offset) {
        Vec3 top() { return Vec3.atBottomCenterOf(block.above()); }
    }

    enum LaneKind {
        PRESS(7, 1.05f, 20, 6, 5, Messages.STYLE_SPARKS, Blocks.WAXED_EXPOSED_CUT_COPPER),
        CRYPT_PRESS(2, 0.48f, 16, 60, 6, Messages.STYLE_SPARKS, Blocks.WAXED_EXPOSED_CUT_COPPER),
        SLAG(9, 1.05f, 24, 7, 6, Messages.STYLE_FIRE, Blocks.WAXED_WEATHERED_CUT_COPPER),
        BELL(7, 0.9f, 24, 5, 5, Messages.STYLE_RUNE, Blocks.WAXED_OXIDIZED_CUT_COPPER);

        final int length, warning;
        final float halfWidth, enemyDamage, playerDamage;
        final byte style;
        final net.minecraft.world.level.block.Block marker;

        LaneKind(int length, float halfWidth, int warning, float enemyDamage, float playerDamage, byte style,
                 net.minecraft.world.level.block.Block marker) {
            this.length = length;
            this.halfWidth = halfWidth;
            this.warning = warning;
            this.enemyDamage = enemyDamage;
            this.playerDamage = playerDamage;
            this.style = style;
            this.marker = marker;
        }

        static LaneKind forType(String type) {
            return switch (type) {
                case "press" -> PRESS;
                case PressCrypt.PRESS -> CRYPT_PRESS;
                case "slag" -> SLAG;
                case "bell" -> BELL;
                default -> null;
            };
        }

        AttackShape.Line shape(BlockPos center, RoomExtra.Hazard hazard) {
            Vec3 start = ArenaBuilder.standPos(center, hazard.pos()[0], hazard.pos()[1]);
            Direction dir = Direction.byName(hazard.dir());
            Vec3 end = start.add(dir.getStepX() * length, 0, dir.getStepZ() * length);
            return new AttackShape.Line(start.x, start.y, start.z, end.x, end.z, halfWidth);
        }
    }

    private static final class Lane {
        final LaneKind kind;
        final AttackShape.Line shape;
        final BlockPos pedal;
        int triggerAt = -1;
        int readyAt;

        Lane(LaneKind kind, AttackShape.Line shape, BlockPos pedal) {
            this.kind = kind;
            this.shape = shape;
            this.pedal = pedal;
        }

        void reset() {
            triggerAt = -1;
            readyAt = 0;
        }
    }

    private final Run run;
    private final SlagStage slagStage;
    private final SlagBridge bridge;
    private final List<Urn> urns = new ArrayList<>();
    private final List<PotFlight> flights = new ArrayList<>();
    private final List<Vec3> carriedBlasts = new ArrayList<>();
    private final List<SlagPool> slagPools = new ArrayList<>();
    private long nextSlagHit;
    private final List<Vent> vents = new ArrayList<>();
    private final Set<Vent> warnedVents = new HashSet<>();
    private final List<Lane> lanes = new ArrayList<>();
    private final List<ArenaDevice> devices = new ArrayList<>();
    private final List<AttackShape.Rect> memorySectors;
    private final List<CollapsingSupport> supports = new ArrayList<>();
    private final BlockPos secretWall;
    private boolean secretOpened;
    private int combatTicks;
    private int bellRecoveryUntil;

    Hazards(Run run, BlockPos center, RoomLayout l) {
        this.run = run;
        bridge = SlagBridge.matches(l) ? new SlagBridge(run, center) : null;
        memorySectors = l.extra().memorySectors().stream()
                .map(a -> new AttackShape.Rect(center.getX() + a.minX(), center.getY() + 1, center.getZ() + a.minZ(),
                        center.getX() + a.maxX() + 1, center.getZ() + a.maxZ() + 1)).toList();
        secretWall = Columbarium.matches(l) ? Columbarium.secretWall(center) : null;
        int i = 0;
        for (RoomExtra.Hazard h : l.extra().hazards()) {
            switch (h.type()) {
                case "conduit", "valve", "relay", "casting_mold" -> devices.add(new ArenaDevice(center.offset(h.pos()[0], 0, h.pos()[1]), h));
                case "pillar" -> supports.add(new CollapsingSupport(center.offset(h.pos()[0], 1, h.pos()[1])));
                case "urn" -> urns.add(new Urn(center.offset(h.pos()[0], 1, h.pos()[1])));
                // сдвиг фазы: решётки бьют по очереди, а не все сразу
                case "steam" -> vents.add(new Vent(center.offset(h.pos()[0], 0, h.pos()[1]), (i++ * 37) % STEAM_PERIOD));
                default -> {
                    LaneKind kind = LaneKind.forType(h.type());
                    if (kind != null) {
                        BlockPos pedal = kind == LaneKind.CRYPT_PRESS
                                ? PressCrypt.pedal(center.offset(h.pos()[0], 0, h.pos()[1]), Direction.byName(h.dir()))
                                : null;
                        lanes.add(new Lane(kind, kind.shape(center, h), pedal));
                    }
                }
            }
        }
        slagStage = "razlom:slag_foundry".equals(l.id()) && l.size() == 37 ? new SlagStage(run, center, devices) : null;
    }

    public SlagStage slagStage() { return slagStage; }
    void finishSlagStage() { if (slagStage != null) slagStage.finish(); }

    /** Только уже видимые предупреждения, те же фигуры, которые увидел игрок. */
    public Vec3 warningAt(AABB box) {
        for (ArenaDevice device : devices) if (device.warning() && device.shape.hits(box)) return device.shape.center();
        for (Lane lane : lanes) if (lane.triggerAt >= 0 && lane.shape.hits(box)) return lane.shape.center();
        for (Urn urn : urns) if (!urn.broken && urn.fuse > 0) {
            Vec3 pos = urn.center();
            if (new AttackShape.Circle(pos.x, pos.y, pos.z, URN_RADIUS).hits(box)) return pos;
        }
        return null;
    }

    public int urnsLeft() {
        return (int) urns.stream().filter(u -> !u.broken).count();
    }

    public int ventCount() {
        return vents.size();
    }

    public int laneCount() {
        return lanes.size();
    }

    private boolean canOperate(ServerPlayer player) {
        return run.playerId().equals(player.getUUID()) && player.serverLevel() == run.level() && player.isAlive()
                && run.phase() == Run.Phase.ARENA && run.waves().encounterActive();
    }

    private void trigger(ServerPlayer player, ArenaDevice device) {
        long now = run.level().getGameTime();
        if (!device.ready(now)) return;
        if (device.kind == ArenaDevice.Kind.RELAY) {
            var nearest = devices.stream().filter(other -> other.kind != ArenaDevice.Kind.RELAY
                            && other.control.distSqr(device.control) <= 64 && other.cooling(now))
                    .min(java.util.Comparator.comparingDouble(other -> other.control.distSqr(device.control)));
            if (nearest.isEmpty()) return;
            nearest.get().accelerate(now);
            run.telemetry().environment(device.kind.key, false);
        }
        device.trigger(player, now);
        run.telemetry().environment(device.kind.key, true);
    }

    public void onFinisher(ServerPlayer player, AttackShape shape) {
        if (bridge != null && canOperate(player)) bridge.strike(player, shape);
    }

    public void onFinisherShot(ServerPlayer player, Vec3 from, Vec3 to) {
        if (bridge != null && canOperate(player)) bridge.shot(player, from, to);
    }

    boolean pendingBridgeCollapse() {
        return bridge != null && bridge.pending();
    }

    public void onProjectile(ServerPlayer player, Vec3 from, Vec3 to) {
        if (run.pressCrypt() != null && run.playerId().equals(player.getUUID())) run.pressCrypt().shotMask(player, from, to);
    }

    public void onDash(ServerPlayer player, Vec3 from, Vec3 to) {
        if (run.pressCrypt() == null || !canOperate(player) || from.distanceToSqr(to) < 0.25) return;
        var start = from.add(0, 0.2, 0);
        var end = to.add(0, 0.2, 0);
        for (Lane lane : lanes) {
            if (lane.pedal == null || lane.triggerAt >= 0 || combatTicks < lane.readyAt) continue;
            var trigger = new AABB(lane.pedal).inflate(0.25, 0, 0.25);
            if (trigger.contains(start) || trigger.contains(end) || trigger.clip(start, end).isPresent()) {
                armCryptPress(player, lane, combatTicks);
                run.telemetry().environment(PressCrypt.PRESS, true);
            }
        }
    }

    private void armCryptPress(ServerPlayer player, Lane lane, int elapsed) {
        lane.triggerAt = elapsed + lane.kind.warning;
        warnLane(player, lane);
    }

    /** Удар игрока фигурой: задетые урны загораются. */
    public void onStrike(ServerPlayer p, AttackShape shape) {
        if (run.pressCrypt() != null && run.playerId().equals(p.getUUID())) run.pressCrypt().strikeMask(p, shape);
        if (canOperate(p)) {
            for (ArenaDevice device : devices) {
                if ((device.kind == ArenaDevice.Kind.RELAY
                        || device.kind == ArenaDevice.Kind.VALVE && shape instanceof AttackShape.Circle)
                        && shape.hits(new AABB(device.control))) trigger(p, device);
            }
        }
        if (shape instanceof AttackShape.Circle) {
            if (slagStage != null && canOperate(p)) for (Vec3 piece : slagStage.shatter(shape)) {
                burst(p, "slag_shards", new AttackShape.Circle(piece.x, piece.y, piece.z, 2), 15, 5, 0.4, 0.1);
                if (RunManager.get(p) != run) return;
            }
            strikeSecret(p, shape);
            for (CollapsingSupport support : supports) {
                if (support.strike(p, shape)) run.telemetry().environment("pillar", true);
            }
            for (Lane lane : lanes) {
                if (lane.kind == LaneKind.BELL && shape.hits(new AABB(bellFoot(lane))) && armBell(p, lane)) {
                    run.telemetry().environment("bell", true);
                    break;
                }
            }
        }
        for (Urn u : urns) if (!u.broken && u.fuse < 0 && shape.hits(new AABB(u.block))) lightByPlayer(p, u);
    }

    /** Брошенный молот прошёл через объём: задетые урны загораются. */
    public void onSweep(ServerPlayer p, AABB box, boolean outbound) {
        if (run.pressCrypt() != null && run.playerId().equals(p.getUUID()))
            run.pressCrypt().sweepMask(p, box);
        if (outbound && canOperate(p)) {
            for (ArenaDevice device : devices) {
                if (device.acceptsThrow() && box.intersects(new AABB(device.control))) {
                    trigger(p, device);
                }
            }
        }
        for (Urn u : urns) if (!u.broken && u.fuse < 0 && box.intersects(new AABB(u.block))) lightByPlayer(p, u);
    }

    private void strikeSecret(ServerPlayer p, AttackShape shape) {
        if (secretWall != null && !secretOpened && shape.hits(Columbarium.secretFace(secretWall))) openSecret(p);
    }

    /** Руна поджигает ближайшую урну, когда она угрожает цели. */
    public BlockPos urnNear(ServerPlayer target, Vec3 mage) {
        if (secretWall == null || run.phase() != Run.Phase.ARENA) return null;
        Urn best = null;
        double distance = URN_RADIUS * URN_RADIUS;
        for (Urn urn : urns) {
            double next = urn.center().distanceToSqr(target.position());
            if (!urn.broken && urn.fuse < 0 && next <= distance && urn.center().distanceToSqr(mage) <= 100) {
                best = urn;
                distance = next;
            }
        }
        return best == null ? null : best.block;
    }

    public boolean igniteUrn(ServerPlayer target, BlockPos block) {
        if (run.phase() != Run.Phase.ARENA) return false;
        for (Urn urn : urns) {
            if (urn.block.equals(block) && !urn.broken && urn.fuse < 0) {
                light(target, urn);
                return true;
            }
        }
        return false;
    }

    /** Эхо Звонаря приводит в движение ближайший доступный колокол. */
    public boolean resonateBell(ServerPlayer p, Vec3 origin) {
        Lane nearest = null;
        double range = 12 * 12;
        for (Lane lane : lanes) {
            if (lane.kind != LaneKind.BELL || combatTicks < lane.readyAt) continue;
            double distance = origin.distanceToSqr(Vec3.atCenterOf(bellFoot(lane)));
            if (distance <= range) {
                nearest = lane;
                range = distance;
            }
        }
        return nearest != null && armBell(p, nearest);
    }

    private boolean armBell(ServerPlayer p, Lane lane) {
        if (run.phase() != Run.Phase.ARENA || !run.waves().encounterActive()
                || combatTicks < bellRecoveryUntil || combatTicks < lane.readyAt
                || lanes.stream().anyMatch(e -> e.kind == LaneKind.BELL && e.triggerAt >= 0)) return false;
        lane.triggerAt = combatTicks + lane.kind.warning;
        setBellMoving(lane, true);
        warnLane(p, lane);
        return true;
    }

    private static BlockPos bellFoot(Lane lane) {
        return BlockPos.containing(lane.shape.sx(), lane.shape.y(), lane.shape.sz());
    }

    private void setBellMoving(Lane lane, boolean moving) {
        BlockPos anchor = bellFoot(lane).above(3);
        var level = run.level();
        var state = level.getBlockState(anchor);
        if (state.is(ModRegistry.DECOR_ANCHOR.get()) && "ossuary_bell".equals(DecorAnchorBlock.model(state).id)) {
            level.setBlock(anchor, state.setValue(DecorAnchorBlock.OPEN, moving), ArenaBuilder.FLAGS);
        }
    }

    private void openSecret(ServerPlayer p) {
        secretOpened = true;
        ServerLevel level = run.level();
        for (BlockPos pos : BlockPos.betweenClosed(secretWall.west(), secretWall.east().above())) {
            level.levelEvent(2001, pos, net.minecraft.world.level.block.Block.getId(level.getBlockState(pos)));
            level.setBlock(pos, Blocks.AIR.defaultBlockState(), ArenaBuilder.FLAGS);
        }
        run.giveGold(p, 50);
        p.displayClientMessage(net.minecraft.network.chat.Component.translatable("razlom.msg.columbarium_secret"), false);
    }

    private void lightByPlayer(ServerPlayer p, Urn urn) {
        run.telemetry().environment("urn", true);
        light(p, urn);
    }

    private void light(ServerPlayer p, Urn u) {
        light(p, u, URN_FUSE);
    }

    private void light(ServerPlayer p, Urn u, int fuse) {
        u.fuse = fuse;
        Vec3 c = u.center();
        Net.toPlayer(p, new Messages.Telegraph(-1, Messages.STYLE_FIRE, fuse, new AttackShape.Circle(c.x, c.y, c.z, URN_RADIUS)));
        run.level().playSound(null, c.x, c.y, c.z, SoundEvents.DECORATED_POT_HIT, SoundSource.BLOCKS, 1f, 0.6f);
        run.level().sendParticles(ParticleTypes.LAVA, c.x, c.y + 0.6, c.z, 6, 0.2, 0.2, 0.2, 0);
    }

    public BlockPos findPotLanding(Vec3 target) {
        var start = BlockPos.containing(target.x, run.arenaCenter().y, target.z);
        if (clearPotLanding(start)) return start;
        for (int distance = 1; distance <= 2; distance++) {
            for (Direction direction : Direction.Plane.HORIZONTAL) {
                var candidate = start.relative(direction, distance);
                if (clearPotLanding(candidate)) return candidate;
            }
        }
        return null;
    }

    private boolean clearPotLanding(BlockPos block) {
        ServerLevel level = run.level();
        var floor = block.below();
        return run.allowSupportAt(Vec3.atBottomCenterOf(block)) && level.isPositionEntityTicking(block)
                && level.getBlockState(block).isAir()
                && level.getBlockState(floor).isFaceSturdy(level, floor, Direction.UP)
                && flights.stream().noneMatch(flight -> flight.target.equals(block))
                && urns.stream().noneMatch(urn -> !urn.broken && urn.block.equals(block));
    }

    public void launchPot(Vec3 from, BlockPos target) {
        if (flights.size() < 6) flights.add(new PotFlight(from, target, run.level().getGameTime()));
    }

    boolean hasCarriedBlast() { return !carriedBlasts.isEmpty(); }

    public void detonateCarriedPot(Vec3 position) {
        carriedBlasts.add(position);
    }

    public void addSlagPool(Vec3 position) {
        if (slagPools.size() < 12 && run.allowSupportAt(position)) {
            slagPools.add(new SlagPool(position, run.level().getGameTime() + 40));
        }
    }

    public Vec3 nearestNiche(Vec3 origin) {
        return urns.stream().filter(urn -> !urn.thrown && (!urn.broken || !urn.restored))
                .filter(urn -> urn.center().distanceToSqr(origin) <= 144)
                .min(java.util.Comparator.<Urn>comparingInt(urn -> urn.broken ? 0 : 1)
                        .thenComparingDouble(urn -> urn.center().distanceToSqr(origin)))
                .map(Urn::center).orElseGet(() -> run.spawnPoints().stream()
                        .min(java.util.Comparator.comparingDouble(origin::distanceToSqr)).orElse(origin));
    }

    public void restoreNiche(Vec3 point) {
        var block = BlockPos.containing(point);
        for (Urn urn : urns) {
            if (urn.thrown || urn.restored || !urn.broken || !urn.block.equals(block)
                    || !run.level().getBlockState(block).isAir()) continue;
            run.level().setBlock(block, Blocks.DECORATED_POT.defaultBlockState(), ArenaBuilder.FLAGS);
            run.level().setBlock(block.below(), Blocks.MAGMA_BLOCK.defaultBlockState(), ArenaBuilder.FLAGS);
            urn.fuse = -1;
            urn.broken = false;
            urn.restored = true;
            return;
        }
    }

    private void tickEnemyHazards(ServerPlayer p, boolean active) {
        ServerLevel level = run.level();
        if (!active) {
            for (Urn urn : urns) if (urn.thrown && !urn.broken) removeThrownPot(urn);
            urns.removeIf(urn -> urn.thrown);
            flights.clear();
            carriedBlasts.clear();
            slagPools.clear();
            return;
        }
        var pendingBlasts = List.copyOf(carriedBlasts);
        carriedBlasts.clear();
        for (Vec3 point : pendingBlasts) {
            explodeAt(p, point, true);
            if (RunManager.get(p) != run) return;
        }
        long now = level.getGameTime();
        for (var it = flights.iterator(); it.hasNext();) {
            PotFlight flight = it.next();
            Vec3 target = Vec3.atBottomCenterOf(flight.target);
            double progress = Math.min(1, (now - flight.start) / 14.0);
            Vec3 point = flight.from.lerp(target, progress).add(0, 2.5 * 4 * progress * (1 - progress), 0);
            if (progress < 1) {
                var clay = new net.minecraft.core.particles.BlockParticleOption(ParticleTypes.BLOCK, Blocks.TERRACOTTA.defaultBlockState());
                level.sendParticles(clay, point.x, point.y, point.z, 10, .15, .15, .15, 0);
                continue;
            }
            it.remove();
            var landing = findPotLanding(target);
            if (landing == null) landing = findPotLanding(flight.from);
            if (landing != null) {
                Urn urn = new Urn(landing);
                urn.thrown = true;
                urns.add(urn);
                level.setBlock(landing, Blocks.DECORATED_POT.defaultBlockState(), ArenaBuilder.FLAGS);
                light(p, urn, 61);
            }
        }
        slagPools.removeIf(pool -> pool.expiresAt <= now);
        for (SlagPool pool : slagPools) {
            Vec3 point = pool.point;
            if (now % 5 == 0) level.sendParticles(ParticleTypes.FLAME, point.x, point.y + 0.10, point.z, 7, .3, .04, .3, .003);
            if (now >= nextSlagHit && !run.combat().isInvulnerable(p)
                    && new AttackShape.Circle(point.x, point.y, point.z, 0.85f).hits(p.getBoundingBox())) {
                nextSlagHit = now + 10;
                run.telemetry().hazardDamage("slag_pool", () -> p.hurt(Damage.source(level, ModRegistry.DMG_BURN, null), 1));
            }
        }
    }

    private void removeThrownPot(Urn urn) {
        var level = run.level();
        if (level.getBlockState(urn.block).is(Blocks.DECORATED_POT)) {
            level.setBlock(urn.block, Blocks.AIR.defaultBlockState(), ArenaBuilder.FLAGS);
        }
    }

    /** @param active идут волны: решётки работают только в бою */
    void tick(ServerPlayer p, boolean active) {
        ServerLevel level = run.level();
        tickEnemyHazards(p, active);
        if (RunManager.get(p) != run) return;
        if (bridge != null) bridge.tick(p);
        if (RunManager.get(p) != run) return;
        urns.removeIf(urn -> urn.thrown && urn.broken);
        for (ArenaDevice device : devices) {
            if (device.tick(level, active)) {
                if (device.kind == ArenaDevice.Kind.MOLD) {
                    burst(p, device.kind.key, device.shape, device.kind.damage, 5, .7, .2);
                    if (RunManager.get(p) != run) return;
                    continue;
                }
                run.telemetry().environment(device.kind.key, false);
                for (LivingEntity enemy : enemiesIn(device.shape)) {
                    boolean pulls = device.kind == ArenaDevice.Kind.CONDUIT;
                    int hitStop = pulls && enemy instanceof RiftEnemy riftEnemy ? riftEnemy.core().hitStop() : 3;
                    if (slagStage != null && !pulls && enemy instanceof com.razlom.entity.SlagGrabber slag) {
                        slagStage.quench(slag, p, device);
                    }
                    Damage.playerHits(p, enemy, device.kind.damage, Damage.Kind.ENVIRONMENT,
                            device.shape.center(), false, true, pulls ? -0.75 : 1.0, hitStop);
                    if (slagStage == null && enemy instanceof com.razlom.entity.SlagGrabber slag) slag.staggerFromDevice();
                    if (enemy instanceof com.razlom.entity.NameKeeper keeper) keeper.staggerFromDevice();
                    if (!pulls && enemy.isAlive() && !(enemy instanceof com.razlom.entity.SlagGrabber)) {
                        enemy.setDeltaMovement(enemy.getDeltaMovement().add(0, 0.65, 0));
                        enemy.hurtMarked = true;
                    }
                }
            }
            if (active && device.pulling(level.getGameTime()) && level.getGameTime() % 3 == 0) {
                for (LivingEntity enemy : enemiesIn(device.shape)) {
                    if (enemy instanceof com.razlom.entity.SlagGrabber) continue;
                    Vec3 offset = device.shape.center().subtract(enemy.position());
                    Vec3 flat = new Vec3(offset.x, 0, offset.z);
                    if (flat.lengthSqr() > 0.36) {
                        enemy.setDeltaMovement(enemy.getDeltaMovement().add(flat.normalize().scale(0.2)));
                        enemy.hurtMarked = true;
                    }
                }
            }
        }
        for (Urn u : urns) {
            if (u.fuse > 0 && --u.fuse == 0) explode(p, u);
        }
        for (CollapsingSupport support : supports) {
            AttackShape.Rect fall = support.tick(level);
            if (fall != null) {
                List<LivingEntity> occupants = enemiesIn(fall);
                burst(p, "pillar", fall, 12, 12, 1.2, 0.2);
                support.leaveRubble(level, p, occupants);
            }
        }
        if (!active) {
            combatTicks = 0;
            bellRecoveryUntil = 0;
            for (Lane lane : lanes) {
                if (lane.kind == LaneKind.BELL && lane.triggerAt >= 0) setBellMoving(lane, false);
            }
            warnedVents.clear();
            lanes.forEach(Lane::reset);
            return;
        }
        int combatTick = combatTicks++;
        tickLanes(p, combatTick);
        if (!memorySectors.isEmpty() && combatTick >= 24) tickMemory(p, combatTick - 24);
        // Проклятые урны: загораются сами, когда рядом враг
        if (run.modifier() == Run.Modifier.CURSED_URNS && level.getGameTime() % 5 == 0) {
            for (Urn u : urns) {
                if (u.broken || u.fuse >= 0) continue;
                if (!level.getEntitiesOfClass(LivingEntity.class, new AABB(u.block).inflate(1.2),
                        e -> e instanceof RiftEnemy && e.isAlive()).isEmpty()) light(p, u);
            }
        }
        // Тлеющий пол: решётки бьют вдвое чаще
        int period = run.modifier() == Run.Modifier.SMOLDER ? STEAM_PERIOD / 2 : STEAM_PERIOD;
        for (Vent v : vents) {
            int t = (combatTick + v.offset) % period;
            Vec3 c = v.top();
            if (t == 0) {
                warnedVents.add(v);
                Net.toPlayer(p, new Messages.Telegraph(-1, Messages.STYLE_SPARKS, STEAM_WARN, new AttackShape.Circle(c.x, c.y, c.z, STEAM_RADIUS)));
                level.playSound(null, c.x, c.y, c.z, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.6f, 1.4f);
                level.sendParticles(ParticleTypes.WHITE_SMOKE, c.x, c.y + 0.1, c.z, 8, 0.3, 0.05, 0.3, 0.01);
            } else if (t == STEAM_WARN && warnedVents.remove(v)) {
                burst(p, "steam", new AttackShape.Circle(c.x, c.y, c.z, STEAM_RADIUS), STEAM_DMG, STEAM_DMG, 0, 0.75);
                level.playSound(null, c.x, c.y, c.z, SoundEvents.LAVA_EXTINGUISH, SoundSource.BLOCKS, 1f, 0.7f);
                level.sendParticles(ParticleTypes.CLOUD, c.x, c.y + 0.5, c.z, 30, 0.25, 1.0, 0.25, 0.04);
            }
        }
    }

    private void tickMemory(ServerPlayer p, int elapsed) {
        int wave = run.waves().wave();
        int period = Math.max(48, 72 - 8 * wave);
        int available = Math.min(memorySectors.size(), wave + 1);
        int tick = elapsed % period;
        AttackShape.Rect sector = memorySectors.get((elapsed / period + wave) % available);
        ServerLevel level = run.level();
        BlockPos source = BlockPos.containing(sector.center());
        if (tick == 0) {
            Net.toPlayer(p, new Messages.Telegraph(-1, Messages.STYLE_MEMORY, 24, sector));
            level.playSound(null, source, SoundEvents.SOUL_ESCAPE.value(), SoundSource.BLOCKS, 1f, 0.7f);
        } else if (tick == 24) {
            burst(p, "memory", sector, 5, 5, 0.3, 0.1);
            for (Vec3 pos : sector.telegraphPoints(0.9)) {
                level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, pos.x, pos.y, pos.z, 3, 0.15, 0.35, 0.15, 0.05);
            }
            level.playSound(null, source, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 1f, 0.65f);
        }
    }

    /** Пресс реагирует на цель. Шлак проходит по очереди вдоль отмеченных дорожек. */
    private void tickLanes(ServerPlayer p, int elapsed) {
        int tick = elapsed % Math.max(120, lanes.size() * 65);
        for (int i = 0; i < lanes.size(); i++) {
            Lane lane = lanes.get(i);
            if (lane.kind == LaneKind.CRYPT_PRESS) {
                if (elapsed == lane.triggerAt) {
                    hitLane(p, lane);
                    lane.triggerAt = -1;
                    lane.readyAt = elapsed + 65;
                } else if (lane.triggerAt < 0 && elapsed >= lane.readyAt && elapsed % 180 == 30 + (i / 5) * 45) {
                    armCryptPress(p, lane, elapsed);
                }
            } else if (lane.kind == LaneKind.PRESS) {
                if (elapsed == lane.triggerAt) {
                    hitLane(p, lane);
                    lane.triggerAt = -1;
                    lane.readyAt = elapsed + 90;
                } else if (lane.triggerAt < 0 && elapsed >= Math.max(16, lane.readyAt)
                        && (lane.shape.hits(p.getBoundingBox()) || !enemiesIn(lane.shape).isEmpty())) {
                    warnLane(p, lane);
                    lane.triggerAt = elapsed + lane.kind.warning;
                }
            } else if (lane.kind == LaneKind.BELL) {
                if (elapsed == lane.triggerAt) {
                    setBellMoving(lane, false);
                    hitLane(p, lane);
                    lane.triggerAt = -1;
                    lane.readyAt = elapsed + 320;
                    bellRecoveryUntil = elapsed + 16;
                } else if (tick == 25 + i * 65) armBell(p, lane);
            } else if (slagStage == null || !slagStage.started()) {
                int start = 25 + i * 65;
                if (tick == start) warnLane(p, lane);
                else if (tick == start + lane.kind.warning) hitLane(p, lane);
            }
        }
    }

    private void warnLane(ServerPlayer p, Lane lane) {
        Net.toPlayer(p, new Messages.Telegraph(-1, lane.kind.style, lane.kind.warning, lane.shape));
        run.level().playSound(null, lane.kind == LaneKind.BELL ? bellFoot(lane).above(3) : BlockPos.containing(lane.shape.center()),
                switch (lane.kind) {
                    case PRESS, CRYPT_PRESS -> SoundEvents.PISTON_EXTEND;
                    case SLAG -> SoundEvents.LAVA_POP;
                    case BELL -> SoundEvents.BELL_RESONATE;
                },
                SoundSource.BLOCKS, 1f, 0.75f);
    }

    private void hitLane(ServerPlayer p, Lane lane) {
        burst(p, lane.kind.name().toLowerCase(java.util.Locale.ROOT), lane.shape, lane.kind.enemyDamage, lane.kind.playerDamage, lane.kind == LaneKind.BELL ? 1.1 : 0.45, 0.15);
        var particles = switch (lane.kind) {
            case PRESS, CRYPT_PRESS -> ParticleTypes.CRIT;
            case SLAG -> ParticleTypes.FLAME;
            case BELL -> ParticleTypes.SOUL;
        };
        for (Vec3 pos : lane.shape.telegraphPoints(0.8)) {
            run.level().sendParticles(particles, pos.x, pos.y, pos.z, 2, 0.15, 0.2, 0.15, 0.04);
        }
        run.level().playSound(null, lane.kind == LaneKind.BELL ? bellFoot(lane).above(3) : BlockPos.containing(lane.shape.center()),
                switch (lane.kind) {
                    case PRESS, CRYPT_PRESS -> SoundEvents.ANVIL_LAND;
                    case SLAG -> SoundEvents.LAVA_EXTINGUISH;
                    case BELL -> SoundEvents.BELL_BLOCK;
                },
                SoundSource.BLOCKS, 1f, 0.8f);
    }

    private void explode(ServerPlayer p, Urn u) {
        u.broken = true;
        ServerLevel level = run.level();
        if (u.thrown) {
            removeThrownPot(u);
        } else {
            level.setBlock(u.block, Blocks.AIR.defaultBlockState(), ArenaBuilder.FLAGS);
            // Погасить светящееся дно урны.
            if (level.getBlockState(u.block.below()).is(Blocks.MAGMA_BLOCK)) {
                level.setBlock(u.block.below(), Blocks.CRACKED_POLISHED_BLACKSTONE_BRICKS.defaultBlockState(), ArenaBuilder.FLAGS);
            }
        }
        explodeAt(p, u.center(), u.thrown);
    }

    private void explodeAt(ServerPlayer p, Vec3 c, boolean thrown) {
        ServerLevel level = run.level();
        var blast = new AttackShape.Circle(c.x, c.y, c.z, URN_RADIUS);
        strikeSecret(p, blast);
        for (CollapsingSupport support : supports) support.strike(p, blast);
        burst(p, thrown ? "enemy_urn" : "urn", blast, URN_DMG_ENEMY, thrown ? 6 : URN_DMG_PLAYER, 1.4, 0.35);
        level.playSound(null, c.x, c.y, c.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.BLOCKS, 0.9f, 0.8f);
        level.sendParticles(ParticleTypes.EXPLOSION, c.x, c.y + 0.5, c.z, 1, 0, 0, 0, 0);
        level.sendParticles(ParticleTypes.FLAME, c.x, c.y + 0.4, c.z, 40, 0.8, 0.3, 0.8, 0.08);
        level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, c.x, c.y + 0.4, c.z, 15, 0.6, 0.3, 0.6, 0.05);
        Net.toTrackingAndSelf(p, Messages.Fx.at(Messages.FX_SLAM, c.x, c.y, c.z, URN_RADIUS));
        Net.toPlayer(p, Messages.Fx.at(Messages.FX_SHAKE, 0, 0, 0, 0.8f));
    }

    /** Удар по кругу: враги и игрок внутри получают урон и толчок (kb — от центра, up — вверх). */
    private void burst(ServerPlayer p, String cause, AttackShape shape, float dmgEnemy, float dmgPlayer, double kb, double up) {
        run.telemetry().environment(cause, false);
        ServerLevel level = run.level();
        Vec3 c = shape.center();
        for (LivingEntity e : enemiesIn(shape)) {
            float dealt = Damage.playerHits(p, e, dmgEnemy, Damage.Kind.ENVIRONMENT, c, false, true, kb, 3);
            if (dealt > 0 && up > 0) e.setDeltaMovement(e.getDeltaMovement().add(0, up, 0));
            if (dealt > 0) e.hurtMarked = true;
        }
        if (p.isAlive() && shape.hits(p.getBoundingBox()) && !run.combat().isInvulnerable(p)) {
            run.telemetry().hazardDamage(cause, () -> {
                if (!p.hurt(Damage.source(level, ModRegistry.DMG_BURN, null), dmgPlayer) || RunManager.get(p) != run) return;
                Vec3 d = new Vec3(p.getX() - c.x, 0, p.getZ() - c.z);
                Vec3 push = d.lengthSqr() > 1e-4 ? d.normalize().scale(kb * 0.5) : Vec3.ZERO;
                p.setDeltaMovement(p.getDeltaMovement().add(push.x, up, push.z));
                p.hurtMarked = true;
            });
        }
    }

    private List<LivingEntity> enemiesIn(AttackShape shape) {
        Vec3 c = shape.center();
        double radius = shape.reach() + 2;
        AABB area = new AABB(c.x - radius, c.y - 2, c.z - radius,
                c.x + radius, c.y + AttackShape.HEIGHT + 2, c.z + radius);
        return run.level().getEntitiesOfClass(LivingEntity.class, area,
                e -> e instanceof RiftEnemy enemy && enemy.core().runId == run.id() && e.isAlive()
                        && shape.hits(e.getBoundingBox()));
    }

}
