package com.razlom.run;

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
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.function.Predicate;

/** Настил над шлаком и две одноразовые опоры боковых секций. */
final class SlagBridge {
    static final String ID = "razlom:slag_bridge";
    static final int DEPTH = 4;
    static final int FLOOR_Y = -4;
    private static final int WARNING = 16;
    private static final int BASIN_EDGE = 7;
    private static final int DECK_EDGE = 3;
    private static final int END = 16;
    private static final int PAD_START = 8;
    private static final int SECTION_END = 2;

    private final Run run;
    private final BlockPos center;
    private final List<Support> supports;
    private final AABB slag;

    private static final class Support {
        final int x;
        final AABB column;
        final AttackShape.Rect section;
        long fallAt = -1;
        boolean collapsed;

        Support(BlockPos center, int x) {
            this.x = x;
            BlockPos base = center.offset(x, 1, 0);
            column = new AABB(base).expandTowards(0, 2, 0);
            section = new AttackShape.Rect(base.getX(), base.getY(), center.getZ() - SECTION_END,
                    base.getX() + 1, center.getZ() + SECTION_END + 1);
        }
    }

    SlagBridge(Run run, BlockPos center) {
        this.run = run;
        this.center = center;
        supports = List.of(new Support(center, -DECK_EDGE), new Support(center, DECK_EDGE));
        slag = new AABB(center.getX() - BASIN_EDGE, center.getY() + FLOOR_Y, center.getZ() - END,
                center.getX() + BASIN_EDGE + 1, center.getY() - 1.5, center.getZ() + END + 1);
    }

    static boolean matches(RoomLayout layout) { return ID.equals(layout.id()); }

    private static boolean deck(int x, int z) {
        return Math.abs(x) <= (Math.abs(z) >= PAD_START ? 4 : DECK_EDGE);
    }

    static boolean supportsSpawn(ServerLevel level, BlockPos center, Vec3 point) {
        var floor = BlockPos.containing(point.x, center.getY(), point.z);
        int x = floor.getX() - center.getX(), z = floor.getZ() - center.getZ();
        return Math.abs(z) <= END && deck(x, z) && level.getBlockState(floor).isFaceSturdy(level, floor, Direction.UP);
    }

    static void build(ServerLevel level, BlockPos center) {
        for (int x = -BASIN_EDGE; x <= BASIN_EDGE; x++) {
            for (int z = -END; z <= END; z++) {
                int opening = deck(x, z) ? -2 : 0;
                for (int y = FLOOR_Y + 1; y <= opening; y++) put(level, center.offset(x, y, z), Blocks.AIR);
                put(level, center.offset(x, FLOOR_Y, z),
                        Math.floorMod(x + 2 * z, 9) == 0 ? Blocks.SHROOMLIGHT : Blocks.MAGMA_BLOCK);
            }
        }
        for (int side : new int[]{-1, 1}) {
            var base = center.offset(side * DECK_EDGE, 1, 0);
            put(level, base, Blocks.CRACKED_DEEPSLATE_BRICKS);
            put(level, base.above(), Blocks.CHISELED_DEEPSLATE);
            put(level, base.above(2), Blocks.WAXED_OXIDIZED_CUT_COPPER);
            for (int x = -BASIN_EDGE; x <= BASIN_EDGE; x++) {
                for (int y = FLOOR_Y; y < 0; y++) put(level, center.offset(x, y, side * (END + 1)), Blocks.BLACKSTONE);
            }
        }
        SlagBridgeDecor.dress(level, center);
    }

    void strike(ServerPlayer player, AttackShape shape) {
        arm(player, shape::hits);
    }

    void shot(ServerPlayer player, Vec3 from, Vec3 to) {
        arm(player, column -> column.inflate(.01).clip(from, to).isPresent());
    }

    private void arm(ServerPlayer player, Predicate<AABB> hit) {
        for (var support : supports) {
            if (support.collapsed || support.fallAt >= 0 || !hit.test(support.column)) continue;
            support.fallAt = run.level().getGameTime() + WARNING;
            Net.toPlayer(player, new Messages.Telegraph(-1, Messages.STYLE_FIRE, WARNING, support.section));
            run.level().playSound(null, center.offset(support.x, 1, 0), SoundEvents.DEEPSLATE_BREAK, SoundSource.BLOCKS, 1f, .6f);
            run.telemetry().environment("slag_bridge", true);
        }
    }

    boolean pending() {
        return supports.stream().anyMatch(support -> !support.collapsed && support.fallAt >= 0);
    }

    void tick(ServerPlayer player) {
        ServerLevel level = run.level();
        if (level.getGameTime() % 12 == 0) stirSlag(level);
        for (var support : supports) {
            if (support.collapsed || support.fallAt < 0 || support.fallAt > level.getGameTime()) continue;
            support.collapsed = true;
            collapse(support);
        }
        if (player.getY() < slag.maxY && slag.inflate(0, 1, 0).contains(player.position())) {
            int safeZ = player.getZ() < center.getZ() + .5 ? -11 : 11;
            Vec3 safe = ArenaBuilder.standPos(center, 0, safeZ);
            player.teleportTo(level, safe.x, safe.y, safe.z, player.getYRot(), player.getXRot());
            player.setDeltaMovement(Vec3.ZERO);
            player.fallDistance = 0;
            run.telemetry().hazardDamage("slag_bridge", () -> player.hurt(Damage.source(level, ModRegistry.DMG_BURN, null), 6));
            if (RunManager.get(player) != run) return;
        }
        for (var enemy : level.getEntitiesOfClass(LivingEntity.class, slag,
                e -> ownEnemy(e) && e.getY() < slag.maxY)) {
            Damage.playerHits(player, enemy, 10000, Damage.Kind.ENVIRONMENT, enemy.position(), false, true, 0, 0);
            if (RunManager.get(player) != run) return;
        }
    }

    private void stirSlag(ServerLevel level) {
        int z = (int) ((level.getGameTime() / 12) % 25) - 12;
        for (int side : new int[]{-1, 1}) {
            double x = center.getX() + side * 5.8 + .5;
            double depth = center.getZ() + side * z + .5;
            level.sendParticles(ParticleTypes.LAVA, x, center.getY() + FLOOR_Y + 1.25, depth, 3, .35, .18, .75, .02);
            level.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, x, center.getY() + FLOOR_Y + 1.4, depth,
                    2, .3, .15, .6, .008);
        }
    }

    private boolean ownEnemy(LivingEntity entity) {
        return entity instanceof RiftEnemy enemy && enemy.core().runId == run.id() && entity.isAlive();
    }

    private void collapse(Support support) {
        var level = run.level();
        for (int y = 1; y <= 4; y++) breakBlock(level, center.offset(support.x, y, 0));
        breakBlock(level, center.offset(support.x, 1, -1));
        for (int z = -SECTION_END; z <= SECTION_END; z++) {
            breakBlock(level, center.offset(support.x, 0, z));
            breakBlock(level, center.offset(support.x, -1, z));
        }
        var section = support.section;
        var surface = new AABB(section.minX(), section.y() - .25, section.minZ(),
                section.maxX(), section.y() + .35, section.maxZ());
        for (var enemy : level.getEntitiesOfClass(LivingEntity.class, surface,
                e -> ownEnemy(e) && surface.contains(e.position()))) {
            enemy.teleportTo(enemy.getX(), center.getY() - 2, enemy.getZ());
        }
        level.playSound(null, center.offset(support.x, 0, 0), SoundEvents.ANVIL_LAND, SoundSource.BLOCKS, 1f, .55f);
        level.sendParticles(ParticleTypes.SMOKE, center.getX() + support.x + .5, center.getY() + .4,
                center.getZ() + .5, 32, .4, .45, 1.7, .03);
        run.telemetry().environment("slag_bridge", false);
    }

    private static void breakBlock(ServerLevel level, BlockPos block) {
        level.levelEvent(2001, block, Block.getId(level.getBlockState(block)));
        put(level, block, Blocks.AIR);
    }

    private static void put(ServerLevel level, BlockPos block, Block value) {
        level.setBlock(block, value.defaultBlockState(), ArenaBuilder.FLAGS);
    }
}
