package com.razlom.run;

import com.razlom.combat.AttackShape;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

final class PressCrypt {
    static final String ID = "razlom:press_crypt";
    static final String PRESS = "crypt_press";
    static final int DURATION = 45 * 20;
    private static final int REINFORCEMENT_INTERVAL = 40;

    private enum State { WAITING, ACTIVE, FAILED, SUCCEEDED }

    private final Run run;
    private State state = State.WAITING;
    private long endsAt, nextSpawn;
    private boolean secretFound;

    PressCrypt(Run run) {
        this.run = run;
    }

    static boolean matches(RoomLayout layout) {
        return ID.equals(layout.id());
    }

    static BlockPos pedal(BlockPos floor, Direction direction) {
        return floor.relative(direction, 3).above();
    }

    static BlockPos mask(BlockPos center) {
        return center.offset(12, 2, -5);
    }

    boolean keepsWaveOpen() {
        return state == State.WAITING || state == State.ACTIVE;
    }

    boolean succeeded() {
        return state == State.SUCCEEDED;
    }

    void tick(ServerPlayer player) {
        if (!run.waves().encounterActive() || !keepsWaveOpen()) return;
        long now = run.level().getGameTime();
        if (state == State.WAITING) {
            state = State.ACTIVE;
            endsAt = now + DURATION;
            nextSpawn = now + REINFORCEMENT_INTERVAL;
        }
        if (now >= endsAt) {
            state = State.SUCCEEDED;
            run.waves().endSurvivalWave();
            player.displayClientMessage(Component.translatable("razlom.crypt.success"), true);
            return;
        }
        if (now >= nextSpawn) {
            nextSpawn = now + REINFORCEMENT_INTERVAL;
            run.waves().queuePressureEnemy("imp", 5);
        }
        if ((endsAt - now) % 20 == 0) {
            player.displayClientMessage(Component.translatable("razlom.crypt.timer", (endsAt - now) / 20), true);
        }
    }

    void onDamage(ServerPlayer player) {
        if (state != State.ACTIVE) return;
        state = State.FAILED;
        player.displayClientMessage(Component.translatable("razlom.crypt.failed"), false);
    }

    void strikeMask(ServerPlayer player, AttackShape shape) {
        if (!secretFound && shape.hits(new AABB(mask(run.center())))) openMask(player);
    }

    void sweepMask(ServerPlayer player, AABB sweep) {
        if (!secretFound && sweep.intersects(new AABB(mask(run.center())))) openMask(player);
    }

    void shotMask(ServerPlayer player, Vec3 from, Vec3 to) {
        if (!secretFound && new AABB(mask(run.center())).inflate(0.02).clip(from, to).isPresent()) {
            openMask(player);
        }
    }

    private void openMask(ServerPlayer player) {
        secretFound = true;
        run.level().setBlock(mask(run.center()), Blocks.SHROOMLIGHT.defaultBlockState(), ArenaBuilder.FLAGS);
        run.giveGold(player, 30);
        Guardian.speakKey(player, "press_crypt_secret");
    }
}
