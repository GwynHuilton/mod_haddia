package com.razlom.run;

import com.razlom.block.DecorAnchorBlock;
import com.razlom.combat.AttackShape;
import com.razlom.combat.Damage;
import com.razlom.entity.RiftEnemy;
import com.razlom.entity.SlagGrabber;
import com.razlom.net.Messages;
import com.razlom.net.Net;
import com.razlom.registry.ModRegistry;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Временная геометрия и телеграфы зала Шлакохвата. Живёт ровно одну комнату. */
public final class SlagStage {
    private record Strike(AttackShape shape, long due, float damage, String cause, boolean leap) {}
    private record Summon(Mob mob, long hardens, BlockPos origin) {}
    private record Droplet(Vec3 position, long due, boolean small) {}

    private final Run run;
    private final BlockPos center;
    private final Vec3 floor;
    private final List<ArenaDevice> valves;
    private final List<Strike> strikes = new ArrayList<>();
    private final List<Summon> summons = new ArrayList<>();
    private final List<Droplet> droplets = new ArrayList<>();
    private final Set<BlockPos> columns = new HashSet<>();
    private final Map<BlockPos, BlockState> originalFloor = new LinkedHashMap<>();
    private final Set<ArenaDevice> tempered = new HashSet<>();
    private final boolean[] islands = {true, true, true, true, true, true};
    private int phase;
    private int previousSectors;
    private int previousLead = -1;
    private Vec3 lastPlayer;
    private Vec3 playerMotion = Vec3.ZERO;

    public Vec3 playerMotion() { return playerMotion; }
    private int pours;
    private int castStep;
    private int sinking = -1;
    private int finalValveIsland = -1;
    private int columnsPlaced;
    private long nextPattern, nextSummon, nextSink, sinkAt, poolEnds, openUntil, stunUntil;
    private long nextFloorDamage;
    private long floorArmedAt;
    private byte openKind;
    private ArenaDevice blockedValve;
    private ArenaDevice finalValve;

    SlagStage(Run run, BlockPos center, List<ArenaDevice> devices) {
        this.run = run;
        this.center = center;
        floor = ArenaBuilder.standPos(center, 0, 0);
        valves = devices.stream().filter(device -> device.kind == ArenaDevice.Kind.VALVE).toList();
    }

    public boolean started() { return phase != 0; }
    public int phase() { return phase; }
    public byte window(long now) { return now < openUntil ? openKind : 0; }

    public boolean tick(SlagGrabber boss, ServerPlayer player) {
        long now = run.level().getGameTime();
        Vec3 position = player.position();
        if (lastPlayer != null) {
            Vec3 movement = position.subtract(lastPlayer).multiply(1, 0, 1);
            playerMotion = movement.lengthSqr() > 1 ? Vec3.ZERO : movement;
        }
        lastPlayer = position;
        if (phase == 0) enter(1, boss, player, now);
        float hp = boss.getHealth() / boss.getMaxHealth();
        if (phase == 1 && hp <= 0.65f) enter(2, boss, player, now);
        if (phase == 2 && hp <= 0.30f) enter(3, boss, player, now);
        for (var it = strikes.iterator(); it.hasNext();) {
            var strike = it.next();
            if (now < strike.due()) continue;
            it.remove();
            if (strike.leap()) land(boss, strike.shape().center());
            if (phase == 3) boss.foundryAttackAnimation(false, 6);
            impact(boss, player, strike.shape(), strike.damage(), strike.cause());
            if (RunManager.get(player) != run) return true;
        }
        tickSummons(player, now);
        tickFloor(boss, player, now);
        if (RunManager.get(player) != run) return true;
        if (now < stunUntil || now < openUntil) return true;
        if (phase == 1 && now >= nextPattern) pour(player, now);
        if (phase == 2 && now >= nextSummon) {
            nextSummon = now + 300;
            summonPair(player, now);
        }
        if (phase == 3) {
            if (now >= nextPattern) moltenVolley(boss, player, now);
            if (now >= nextSummon) {
                nextSummon = now + 200;
                for (int i = 0; i < 3; i++) spawn(player, islandPoint(closestIsland(player.position(), i + 1)), false, false, now);
            }
        }
        return phase == 3 || now < stunUntil || now < openUntil;
    }

    private void enter(int next, SlagGrabber boss, ServerPlayer player, long now) {
        phase = next;
        floorArmedAt = now + (next == 3 ? 40 : 20);
        strikes.clear();
        droplets.clear();
        boss.resetFoundryMovement();
        openUntil = stunUntil = poolEnds = 0;
        nextPattern = now + (next == 1 ? 45 : 35);
        nextSummon = now + 85;
        player.displayClientMessage(Component.translatable("razlom.boss.slag.stage" + next), true);
        sound(floor, SoundEvents.ANVIL_LAND, 0.55f);
        if (next > 1) {
            for (var summon : summons) summon.mob().discard();
            summons.clear();
        }
        if (next == 2) {
            BlockPos mold = center.offset(0, 1, -15);
            var block = run.level().getBlockState(mold);
            if (block.is(ModRegistry.DECOR_ANCHOR.get())) {
                run.level().setBlock(mold, block.setValue(DecorAnchorBlock.OPEN, true), ArenaBuilder.FLAGS);
            }
            for (int x : new int[]{-5, 5}) for (int z = -15; z <= 15; z++) {
                paint(x, z, channel(z) ? Blocks.SHROOMLIGHT.defaultBlockState() : Blocks.POLISHED_DEEPSLATE.defaultBlockState());
            }
            return;
        }
        if (next != 3) return;
        finalValve = valves.stream().filter(valve -> valve != blockedValve && !tempered.contains(valve))
                .findFirst().orElse(valves.isEmpty() ? null : valves.getFirst());
        tempered.clear();
        blockedValve = null;
        for (var valve : valves) valve.setBlocked(valve != finalValve);
        if (finalValve != null) {
            finalValve.resetCharge();
            finalValveIsland = islandAt(Vec3.atCenterOf(finalValve.control));
        }
        nextSink = now + 160;
        paintMelt();
    }

    private void pour(ServerPlayer player, long now) {
        nextPattern = now + 115;
        int lead = (player.getX() >= floor.x ? 1 : 0) + (player.getZ() >= floor.z ? 2 : 0);
        if (lead == previousLead) lead = (lead + 1 + run.level().getRandom().nextInt(3)) % 4;
        int pair;
        do {
            int second = (lead + 1 + run.level().getRandom().nextInt(3)) % 4;
            pair = 1 << lead | 1 << second;
        } while (pair == previousSectors);
        previousLead = lead;
        previousSectors = pair;
        for (int i = 0; i < 4; i++) {
            if ((pair & 1 << i) == 0) continue;
            int x = i % 2 == 0 ? -1 : 1, z = i < 2 ? -1 : 1;
            var sector = new AttackShape.Rect(floor.x + (x < 0 ? -17 : 0), floor.y,
                    floor.z + (z < 0 ? -17 : 0), floor.x + (x < 0 ? 0 : 17), floor.z + (z < 0 ? 0 : 17));
            warn(player, sector, 24, 7, "slag_pour", false, now);
            droplets.add(new Droplet(floor.add(x * 7, 0, z * 7), now + 104, false));
        }
        if (++pours % 3 == 2) {
            warn(player, new AttackShape.Circle(floor.x, floor.y, floor.z, 4), 24, 6, "slag_pool", false, now);
            poolEnds = now + 84;
        }
        if (pours % 3 == 0) {
            // После удара остаётся время добежать до ядра.
            strikes.add(new Strike(new AttackShape.Circle(floor.x, floor.y, floor.z, 0), now + 25, 0, "cooling", false));
            nextPattern = now + 125;
        }
    }

    private void moltenVolley(SlagGrabber boss, ServerPlayer player, long now) {
        Vec3 mark = clamp(player.position().add(playerMotion.scale(castStep % 4 == 3 ? 0 : 4)));
        boss.foundryAttackAnimation(true, castStep % 4 == 3 ? 18 : 16);
        if (castStep++ % 4 == 3) {
            Vec3 target = floor.add(mark.x - floor.x, 0, mark.z - floor.z);
            if (safeLanding(boss, target)) {
                warn(player, new AttackShape.Circle(target.x, floor.y, target.z, 3), 18, 11, "slag_leap", true, now);
            } else {
                warn(player, new AttackShape.Circle(mark.x, floor.y, mark.z, 3), 18, 8, "slag_lob", false, now);
            }
            nextPattern = now + 47;
        } else {
            warn(player, new AttackShape.Circle(mark.x, floor.y, mark.z, 1.6f), 16, 8, "slag_lob", false, now);
            nextPattern = now + 22;
        }
    }

    private void warn(ServerPlayer player, AttackShape shape, int delay, float damage, String cause, boolean leap, long now) {
        strikes.add(new Strike(shape, now + delay, damage, cause, leap));
        Net.toPlayer(player, new Messages.Telegraph(-1, Messages.STYLE_FIRE, delay, shape));
        sound(shape.center(), SoundEvents.LAVA_POP, 0.63f);
    }

    private void impact(SlagGrabber boss, ServerPlayer player, AttackShape shape, float damage, String cause) {
        if ("cooling".equals(cause)) {
            open(boss, (byte) 1, 80);
            return;
        }
        var point = shape.center();
        run.level().sendParticles(ParticleTypes.LAVA, point.x, point.y + 0.3, point.z, 14, 1.25, 0.3, 1.25, 0.03);
        sound(point, SoundEvents.LAVA_EXTINGUISH, 0.6f);
        run.telemetry().environment(cause, false);
        if (shape.hits(player.getBoundingBox())) damage(boss, player, cause, damage);
    }

    private void damage(SlagGrabber boss, ServerPlayer player, String cause, float amount) {
        run.telemetry().hazardDamage(cause, () -> Damage.enemyHitsPlayer(boss, player, amount));
    }

    private void tickFloor(SlagGrabber boss, ServerPlayer player, long now) {
        Vec3 pos = player.position();
        int x = Mth.floor(pos.x) - center.getX(), z = Mth.floor(pos.z) - center.getZ();
        if (phase == 3) {
            if (sinking >= 0 && now >= sinkAt) {
                islands[sinking] = false;
                sinking = -1;
                paintMelt();
            } else if (sinking < 0 && now >= nextSink) {
                nextSink = now + 160;
                List<Integer> candidates = new ArrayList<>();
                for (int i = 0; i < islands.length; i++) if (islands[i] && i != finalValveIsland) candidates.add(i);
                if (candidates.size() > (finalValveIsland < 0 ? 2 : 1)) {
                    sinking = candidates.get(run.level().getRandom().nextInt(candidates.size()));
                    sinkAt = now + 40;
                    var point = islandPoint(sinking);
                    double width = islandWidth(sinking);
                    Net.toPlayer(player, new Messages.Telegraph(-1, Messages.STYLE_FIRE, 40,
                            new AttackShape.Rect(point.x - width, floor.y, point.z - 6.5, point.x + width, point.z + 6.5)));
                    player.displayClientMessage(Component.translatable("razlom.boss.slag.sinking"), true);
                }
            }
        }
        if (now < floorArmedAt || now < nextFloorDamage || Math.abs(x) > 17 || Math.abs(z) > 17 || pos.y > floor.y + 1.2) return;
        int island = islandAt(pos);
        boolean hot = switch (phase) {
            case 1 -> now < poolEnds && now >= poolEnds - 60 && pos.subtract(floor).horizontalDistanceSqr() <= 16;
            case 2 -> Math.abs(x) == 5 && Math.abs(z) <= 15 && channel(z);
            default -> island < 0 || !islands[island];
        };
        if (hot) {
            nextFloorDamage = now + 15;
            damage(boss, player, "slag_floor", phase == 3 ? 5 : 4);
        }
    }

    private static boolean channel(int z) { return Math.abs(Math.abs(z) - 9) > 1; }

    private Vec3 islandPoint(int i) {
        return floor.add((i % 3 - 1) * 10, 0, i < 3 ? -8 : 8);
    }

    private static double islandWidth(int index) { return index % 3 == 1 ? 4.5 : 5.5; }

    private int islandAt(Vec3 pos) {
        for (int i = 0; i < islands.length; i++) {
            var point = islandPoint(i);
            double width = islandWidth(i);
            if (Math.abs(pos.x - point.x) <= width && Math.abs(pos.z - point.z) <= 6.5) return i;
        }
        return -1;
    }

    private int closestIsland(Vec3 point, int offset) {
        List<Integer> active = new ArrayList<>();
        for (int i = 0; i < islands.length; i++) if (islands[i]) active.add(i);
        active.sort(java.util.Comparator.comparingDouble(i -> islandPoint(i).distanceToSqr(point)));
        return active.get(offset % active.size());
    }

    private void paintMelt() {
        for (int x = -17; x <= 17; x++) for (int z = -17; z <= 17; z++) {
            int i = islandAt(floor.add(x, 0, z));
            if (i >= 0 && islands[i]) paint(x, z, Blocks.POLISHED_BLACKSTONE_BRICKS.defaultBlockState());
            else paint(x, z, (x + z) % 3 == 0 ? Blocks.SHROOMLIGHT.defaultBlockState()
                    : Blocks.WAXED_EXPOSED_CUT_COPPER.defaultBlockState());
        }
    }

    private void paint(int x, int z, BlockState state) {
        BlockPos pos = center.offset(x, 0, z);
        originalFloor.putIfAbsent(pos, run.level().getBlockState(pos));
        run.level().setBlock(pos, state, ArenaBuilder.FLAGS);
    }

    private void tickSummons(ServerPlayer player, long now) {
        summons.removeIf(summon -> !summon.mob().isAlive());
        for (var it = droplets.iterator(); it.hasNext();) {
            var drop = it.next();
            if (now >= drop.due()) {
                spawn(player, drop.position(), false, drop.small(), now);
                it.remove();
            }
        }
        for (var it = summons.iterator(); it.hasNext();) {
            var summon = it.next();
            var mob = summon.mob();
            if (!mob.isAlive()) {
                it.remove();
            } else if (now >= summon.hardens() && columnsPlaced < 4) {
                var pos = mob.blockPosition();
                if (placeColumn(pos, player, mob) || placeColumn(summon.origin(), player, mob)) {
                    mob.discard();
                    it.remove();
                }
            }
        }
    }

    private void summonPair(ServerPlayer player, long now) {
        for (int sign : new int[]{-1, 1}) spawn(player, floor.add(sign * 7, 0, player.getZ() >= floor.z ? -5 : 5), true, false, now);
    }

    public void splitDroplet(Vec3 position) {
        if (phase != 1) return;
        long due = run.level().getGameTime() + 1;
        droplets.add(new Droplet(position.add(1.6, 0, 0), due, true));
        droplets.add(new Droplet(position.add(-1.6, 0, 0), due, true));
    }

    private void spawn(ServerPlayer player, Vec3 position, boolean cast, boolean small, long now) {
        if (summons.size() >= 4) return;
        Mob mob = (cast ? ModRegistry.FOUNDER.get() : phase == 3 ? ModRegistry.COAL_IMP.get()
                : small ? ModRegistry.SLAG_SPLINTER.get() : ModRegistry.SLAG_DROPLET.get()).create(run.level());
        if (mob == null) return;
        for (Vec3 offset : List.of(Vec3.ZERO, new Vec3(2, 0, 0), new Vec3(-2, 0, 0), new Vec3(0, 0, 2), new Vec3(0, 0, -2))) {
            Vec3 point = clamp(position.add(offset));
            mob.setPos(point.x, floor.y, point.z);
            if (!run.level().isPositionEntityTicking(mob.blockPosition()) || !run.level().noCollision(mob, mob.getBoundingBox())
                    || mob.distanceToSqr(player) < 3.5 * 3.5
                    || !run.level().getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class, mob.getBoundingBox().inflate(2.5, 0, 2.5),
                            other -> other.isAlive() && other.position().distanceToSqr(mob.position()) < 2.5 * 2.5).isEmpty()
                    || phase == 3 && (islandAt(point) < 0 || !islands[islandAt(point)])) continue;
            RiftEnemy enemy = (RiftEnemy) mob;
            enemy.core().runId = run.id();
            mob.getPersistentData().putBoolean("RazlomSlagSummon", true);
            mob.getPersistentData().putBoolean("RazlomTactical", true);
            enemy.applyConfigStats();
            mob.getAttribute(Attributes.MAX_HEALTH).setBaseValue(cast ? 30 : phase == 3 ? 10 : small ? 5 : 12);
            mob.setHealth(mob.getMaxHealth());
            if (!small) mob.setCustomName(Component.translatable("razlom.boss.slag." + (cast ? "casting" : phase == 3 ? "spark" : "droplet")));
            mob.setCustomNameVisible(true);
            if (run.level().addFreshEntity(mob)) {
                summons.add(new Summon(mob, cast ? now + 240 : Long.MAX_VALUE, mob.blockPosition()));
                run.level().sendParticles(ParticleTypes.FLAME, point.x, floor.y + 0.3, point.z, 8, 0.28, 0.2, 0.28, 0.03);
            }
            return;
        }
    }

    private boolean placeColumn(BlockPos pos, ServerPlayer player, Mob casting) {
        int x = pos.getX() - center.getX(), z = pos.getZ() - center.getZ();
        if (pos.getY() != center.getY() + 1 || Math.abs(x) > 13 || Math.abs(z) > 13
                || Math.abs(x) == 5 || !run.level().isEmptyBlock(pos) || !run.level().isEmptyBlock(pos.above())) return false;
        var box = new AABB(pos).expandTowards(0, 1, 0);
        if (box.intersects(player.getBoundingBox()) || !run.level().getEntities(casting, box, entity -> entity.isAlive()).isEmpty()) return false;
        run.level().setBlock(pos, Blocks.CHISELED_POLISHED_BLACKSTONE.defaultBlockState(), ArenaBuilder.FLAGS);
        run.level().setBlock(pos.above(), Blocks.WAXED_WEATHERED_CUT_COPPER.defaultBlockState(), ArenaBuilder.FLAGS);
        columns.add(pos.immutable());
        columnsPlaced++;
        sound(Vec3.atCenterOf(pos), SoundEvents.ANVIL_LAND, 0.8f);
        return true;
    }

    boolean quench(SlagGrabber boss, ServerPlayer player, ArenaDevice valve) {
        if (phase < 2 || valve == blockedValve || tempered.contains(valve) || phase == 3 && valve != finalValve) return false;
        tempered.add(valve);
        valve.setBlocked(true);
        open(boss, (byte) 2, phase == 3 ? 160 : 120);
        strikes.clear();
        if (phase == 2 && tempered.size() == 2) {
            blockedValve = valves.stream().filter(v -> !tempered.contains(v)).findFirst().orElse(null);
            if (blockedValve != null) blockedValve.setBlocked(true);
            player.displayClientMessage(Component.translatable("razlom.boss.slag.clogged"), true);
        }
        run.telemetry().environment("slag_quench", false);
        sound(boss.position(), SoundEvents.FIRE_EXTINGUISH, 0.65f);
        return true;
    }

    public void rushCollision(SlagGrabber boss) {
        if (phase != 1 || window(run.level().getGameTime()) != 0) return;
        for (var valve : valves) {
            if (new AABB(valve.control).inflate(0.5).intersects(boss.getBoundingBox())) {
                stunUntil = run.level().getGameTime() + 60;
                open(boss, (byte) 1, 60);
                return;
            }
        }
    }

    private void open(SlagGrabber boss, byte kind, int ticks) {
        openKind = kind;
        openUntil = run.level().getGameTime() + ticks;
        boss.openFoundryCore(kind, ticks);
    }

    List<Vec3> shatter(AttackShape strike) {
        List<Vec3> blasts = new ArrayList<>();
        for (var it = columns.iterator(); it.hasNext();) {
            var pos = it.next();
            if (!strike.hits(new AABB(pos).expandTowards(0, 1, 0))) continue;
            it.remove();
            var point = Vec3.atBottomCenterOf(pos);
            blasts.add(point);
            run.level().setBlock(pos, Blocks.AIR.defaultBlockState(), ArenaBuilder.FLAGS);
            run.level().setBlock(pos.above(), Blocks.AIR.defaultBlockState(), ArenaBuilder.FLAGS);
            sound(point, SoundEvents.DEEPSLATE_BREAK, 1f);
        }
        return blasts;
    }

    void finish() {
        for (var summon : summons) summon.mob().discard();
        summons.clear();
        strikes.clear();
        droplets.clear();
        for (var entry : originalFloor.entrySet()) run.level().setBlock(entry.getKey(), entry.getValue(), ArenaBuilder.FLAGS);
        originalFloor.clear();
        for (var pos : columns) {
            run.level().setBlock(pos, Blocks.AIR.defaultBlockState(), ArenaBuilder.FLAGS);
            run.level().setBlock(pos.above(), Blocks.AIR.defaultBlockState(), ArenaBuilder.FLAGS);
        }
        columns.clear();
    }

    private boolean safeLanding(SlagGrabber boss, Vec3 pos) {
        return !run.level().getBlockCollisions(boss, boss.getBoundingBox().move(pos.subtract(boss.position()))).iterator().hasNext();
    }

    private void land(SlagGrabber boss, Vec3 pos) {
        if (safeLanding(boss, pos)) boss.teleportTo(pos.x, pos.y, pos.z);
    }

    private Vec3 clamp(Vec3 pos) {
        return new Vec3(Mth.clamp(pos.x, floor.x - 15.5, floor.x + 15.5), floor.y,
                Mth.clamp(pos.z, floor.z - 15.5, floor.z + 15.5));
    }

    private void sound(Vec3 pos, net.minecraft.sounds.SoundEvent sound, float pitch) {
        run.level().playSound(null, pos.x, pos.y, pos.z, sound, SoundSource.HOSTILE, 1.2f, pitch);
    }
}
