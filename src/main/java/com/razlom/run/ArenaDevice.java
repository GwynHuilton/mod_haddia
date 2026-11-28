package com.razlom.run;

import com.razlom.block.ArenaControlBlock;
import com.razlom.block.DecorAnchorBlock;
import com.razlom.combat.AttackShape;
import com.razlom.registry.ModRegistry;
import com.razlom.net.Messages;
import com.razlom.net.Net;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** Устройство, которое запускает игрок. Перезарядка длится фиксированное время и переживает переход волны. */
final class ArenaDevice {
    enum Kind {
        CONDUIT("conduit", Messages.STYLE_MEMORY, 18, 320, 9),
        VALVE("valve", Messages.STYLE_SPARKS, 22, 280, 13),
        MOLD("casting_mold", Messages.STYLE_FIRE, 18, 320, 12),
        RELAY("relay", Messages.STYLE_SPARKS, 0, 240, 0);

        final String key;

        final byte style;
        final int delay, recharge;
        final float damage;

        Kind(String key, byte style, int delay, int recharge, float damage) {
            this.key = key;
            this.style = style;
            this.delay = delay;
            this.damage = damage;
            this.recharge = recharge;
        }
    }

    final BlockPos control;
    final AttackShape shape;
    final Kind kind;
    private long readyAt, pullUntil, spillUntil;
    private int fuse;
    private boolean blocked;

    void setBlocked(boolean blocked) { this.blocked = blocked; }
    void resetCharge() { readyAt = 0; fuse = 0; }

    ArenaDevice(BlockPos floor, RoomExtra.Hazard hazard) {
        control = floor.above();
        kind = switch (hazard.type()) {
            case "valve" -> Kind.VALVE;
            case "relay" -> Kind.RELAY;
            case "casting_mold" -> Kind.MOLD;
            default -> Kind.CONDUIT;
        };
        Direction direction = Direction.byName(hazard.dir());
        Vec3 at = Vec3.atBottomCenterOf(control);
        Vec3 step = Vec3.atLowerCornerOf(direction.getNormal());
        Vec3 start = at.add(step.scale(1.5));
        Vec3 end = at.add(step.scale(kind == Kind.VALVE || kind == Kind.MOLD ? 10 : 5));
        shape = switch (kind) {
            case VALVE -> new AttackShape.Line(start.x, start.y, start.z, end.x, end.z, 1.15f);
            case MOLD -> new AttackShape.Line(start.x, start.y, start.z, end.x, end.z, 1.25f);
            case CONDUIT -> new AttackShape.Circle(end.x, end.y, end.z, 6f);
            case RELAY -> new AttackShape.Circle(at.x, at.y, at.z, 0f);
        };
    }

    static boolean isDevice(String type) {
        return "valve".equals(type) || "conduit".equals(type) || "relay".equals(type) || "casting_mold".equals(type);
    }

    boolean acceptsThrow() { return kind == Kind.CONDUIT || kind == Kind.MOLD; }

    static BlockPos moldAnchor(BlockPos control) { return control.above(3); }

    static void place(ServerLevel level, BlockPos floor, String type) {
        level.setBlock(floor, Blocks.CHISELED_POLISHED_BLACKSTONE.defaultBlockState(), ArenaBuilder.FLAGS);
        level.setBlock(floor.above(), ModRegistry.ARENA_CONTROL.get().defaultBlockState()
                .setValue(ArenaControlBlock.VALVE, "valve".equals(type))
                .setValue(ArenaControlBlock.RELAY, "relay".equals(type)), ArenaBuilder.FLAGS);
    }

    boolean warning() { return fuse > 0; }

    boolean pulling(long now) { return now < pullUntil; }

    boolean ready(long now) { return !blocked && fuse == 0 && now >= readyAt; }

    boolean cooling(long now) { return !blocked && fuse == 0 && readyAt > now + 1; }

    void accelerate(long now) { readyAt = now + (readyAt - now) / 2; }

    void trigger(ServerPlayer p, long now) {
        fuse = kind.delay;
        readyAt = now + kind.delay + kind.recharge;
        light(p.serverLevel(), false);
        if (kind == Kind.MOLD) showMold(p.serverLevel(), true);
        if (fuse > 0) Net.toPlayer(p, new Messages.Telegraph(-1, kind.style, fuse, shape));
        p.displayClientMessage(Component.translatable("razlom.device." + kind.key), true);
        p.serverLevel().playSound(null, control, SoundEvents.COPPER_BULB_TURN_OFF, SoundSource.BLOCKS, 1.3f, 0.7f);
    }

    boolean tick(ServerLevel level, boolean active) {
        if (!active || blocked) fuse = 0;
        long now = level.getGameTime();
        boolean ready = ready(now);
        light(level, ready);
        if (kind == Kind.MOLD) showMold(level, active && (fuse > 0 || now < spillUntil));
        if (ready && active && now % 20 == 0) {
            level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, control.getX() + 0.5, control.getY() + 1.05,
                    control.getZ() + 0.5, 2, 0.18, 0.08, 0.18, 0.005);
        }
        if (fuse == 0 || --fuse != 0) return false;
        if (kind == Kind.CONDUIT) pullUntil = now + 30;
        if (kind == Kind.MOLD) spillUntil = now + 20;
        var particle = switch (kind) {
            case VALVE -> ParticleTypes.CLOUD;
            case MOLD -> ParticleTypes.FLAME;
            default -> ParticleTypes.SOUL_FIRE_FLAME;
        };
        for (Vec3 point : shape.telegraphPoints(0.65)) {
            level.sendParticles(particle, point.x, point.y, point.z, 3, 0.12, 0.22, 0.12, 0.04);
        }
        var sound = switch (kind) {
            case VALVE -> SoundEvents.PISTON_EXTEND;
            case MOLD -> SoundEvents.LAVA_EXTINGUISH;
            default -> SoundEvents.BELL_RESONATE;
        };
        level.playSound(null, control, sound, SoundSource.BLOCKS, 1.55f, 0.75f);
        return true;
    }

    private void showMold(ServerLevel level, boolean open) {
        var anchor = moldAnchor(control);
        var state = level.getBlockState(anchor);
        if (state.is(ModRegistry.DECOR_ANCHOR.get()) && state.getValue(DecorAnchorBlock.OPEN) != open) {
            level.setBlock(anchor, state.setValue(DecorAnchorBlock.OPEN, open), ArenaBuilder.FLAGS);
        }
    }

    private void light(ServerLevel level, boolean ready) {
        var state = level.getBlockState(control);
        if (state.is(ModRegistry.ARENA_CONTROL.get()) && state.getValue(ArenaControlBlock.LIT) != ready)
            level.setBlock(control, state.setValue(ArenaControlBlock.LIT, ready), ArenaBuilder.FLAGS);
    }
}
