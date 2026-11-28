package com.razlom.client.fx;

import com.razlom.Razlom;
import com.razlom.client.ClientState;
import com.razlom.client.RazlomClientConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/** Атмосфера хаба и забега: цветокоррекция на весь экран, искры, души у маски, далёкий колокол и кузня. */
public final class Atmosphere {
    public static final ResourceLocation POST = ResourceLocation.fromNamespaceAndPath(Razlom.MODID, "shaders/post/necropolis.json");
    private static final int Y = 64;
    private static final Vec3 CASTLE = new Vec3(0.5, Y + 80, -125);
    private static final RandomSource R = RandomSource.create();
    private static int nextBell = 400, nextForge = 260;

    private Atmosphere() {}

    public static boolean inRift() {
        Minecraft mc = Minecraft.getInstance();
        return mc.level != null && mc.player != null
                && mc.level.getBiome(mc.player.blockPosition()).is(com.razlom.run.HubManager.RIFT_BIOME);
    }

    public static void tick(ClientTickEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        boolean rift = inRift();
        // --- цветокоррекция: включена в Разломе, сама снимается за его пределами
        var cur = mc.gameRenderer.currentEffect();
        boolean ours = cur != null && POST.toString().equals(cur.getName());
        boolean want = rift && RazlomClientConfig.POST_FX.get();
        if (want && cur == null) mc.gameRenderer.loadEffect(POST);
        else if (!want && ours) mc.gameRenderer.shutdownEffect();
        if (!rift || mc.isPaused()) return;

        double mult = RazlomClientConfig.PARTICLES.get();
        Vec3 p = mc.player.position();
        if (!ClientState.inRun && p.distanceToSqr(0.5, Y, 0) < 80 * 80) {
            // искры над жаровнями
            for (int s = -1; s <= 1; s += 2) {
                if (R.nextFloat() < 0.35f * mult) {
                    mc.level.addParticle(R.nextFloat() < 0.7f ? ParticleTypes.SMALL_FLAME : ParticleTypes.LAVA,
                            s * 11 + 0.5 + R.nextGaussian() * 0.2, Y + 2.6, -10.5 + R.nextGaussian() * 0.2,
                            R.nextGaussian() * 0.01, 0.04 + R.nextFloat() * 0.05, R.nextGaussian() * 0.01);
                }
            }
            // души поднимаются у щели и по краю маски
            if (R.nextFloat() < 0.25f * mult) {
                mc.level.addParticle(R.nextFloat() < 0.5f ? ParticleTypes.SOUL : ParticleTypes.SOUL_FIRE_FLAME,
                        0.5 + R.nextGaussian() * 2.5, Y + 1.2 + R.nextFloat() * 2, -12.6 + R.nextFloat() * 1.2,
                        0, 0.02 + R.nextFloat() * 0.02, 0.01);
            }
            // пыль в бирюзовом свете перед щелью
            if (R.nextFloat() < 0.3f * mult) {
                mc.level.addParticle(ParticleTypes.WHITE_ASH, 0.5 + R.nextGaussian() * 1.2, Y + 1 + R.nextFloat() * 6, -12 + R.nextFloat() * 3, 0, 0, 0);
            }
        }
        // --- далёкие звуки города (ванильные, с пониженной высотой)
        if (--nextBell <= 0) {
            nextBell = 900 + R.nextInt(900);
            Vec3 dir = CASTLE.subtract(p).normalize().scale(24);
            mc.level.playLocalSound(p.x + dir.x, p.y + 12, p.z + dir.z, SoundEvents.BELL_BLOCK, SoundSource.AMBIENT,
                    1.4f, 0.5f, false);
        }
        if (--nextForge <= 0) {
            nextForge = 240 + R.nextInt(400);
            double a = R.nextDouble() * Mth.TWO_PI;
            mc.level.playLocalSound(p.x + Math.cos(a) * 20, p.y - 6, p.z + Math.sin(a) * 20, SoundEvents.ANVIL_LAND, SoundSource.AMBIENT,
                    0.35f, 0.45f + R.nextFloat() * 0.15f, false);
        }
    }
}
