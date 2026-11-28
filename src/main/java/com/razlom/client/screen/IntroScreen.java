package com.razlom.client.screen;

import com.mojang.blaze3d.vertex.PoseStack;
import com.razlom.client.ClientProxy;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.glfw.GLFW;

/**
 * Заставка появления во Дворе Маски (5 с, только клиент, без библиотек).
 * <ol>
 *   <li>0,0–1,5 с — экран раскалывается трещиной Разлома, половины разъезжаются;</li>
 *   <li>камера проходит по дуге перед маской — заголовок «РАЗЛОМ»;</li>
 *   <li>камера возвращается к игроку под мягким затемнением.</li>
 * </ol>
 * Камера — невидимая клиентская сущность-маркер ({@code Minecraft#setCameraEntity}); ванильный HUD скрыт.
 * Пропуск — клавиша «Пропустить заставку» (по умолчанию F) или Esc. Во время заставки ввод в игру не идёт.
 */
public class IntroScreen extends Screen {
    public static final int TOTAL = 100;
    private static final int OPEN_END = 30, ORBIT_END = 78, SWOOP_END = 94;
    private static final int SKIP_FADE = 7;

    private final Vec3 rift;
    private int age;
    private int skipAt = -1;
    private boolean started;
    private Entity cam;
    private boolean prevHideGui;
    private final long seed;
    private Vec3 anchor;

    public IntroScreen(Vec3 rift) {
        super(Component.translatable("razlom.intro.title"));
        this.rift = rift;
        this.seed = Double.doubleToLongBits(rift.x * 31 + rift.z);
    }

    // ------------------------------------------------------------------ жизненный цикл

    @Override
    protected void init() {
        if (started || minecraft == null || minecraft.level == null || minecraft.player == null) return;
        started = true;
        anchor = minecraft.player.position();
        prevHideGui = minecraft.options.hideGui;
        minecraft.options.hideGui = true;
        cam = EntityType.MARKER.create(minecraft.level);
        if (cam != null) {
            placeCamera(0, true);
            minecraft.setCameraEntity(cam);
        }
        sound(SoundEvents.RESPAWN_ANCHOR_CHARGE, 0.5f, 0.9f);
    }

    @Override
    public void tick() {
        if (minecraft == null || minecraft.player == null) { onClose(); return; }
        age++;
        holdPlayer();
        if (skipAt >= 0) {
            if (age - skipAt >= SKIP_FADE) onClose();
            return;
        }
        switch (age) {
            case 12 -> sound(SoundEvents.END_PORTAL_SPAWN, 1.3f, 0.45f);
            case 34 -> sound(SoundEvents.ANVIL_LAND, 0.5f, 0.55f);
            case 80 -> sound(SoundEvents.BREEZE_JUMP, 0.7f, 0.8f);
            default -> {}
        }
        if (age == SWOOP_END) restoreCamera();
        if (cam != null) placeCamera(age, false);
        embers();
        if (age >= TOTAL) onClose();
    }

    /** Пока камера отвязана, персонаж стоит на месте: камера не меняет положение игрока. */
    private void holdPlayer() {
        var p = minecraft.player;
        if (anchor == null) return;
        p.setDeltaMovement(Vec3.ZERO);
        p.setPos(anchor.x, anchor.y, anchor.z);
        p.fallDistance = 0;
        p.setOnGround(true);
    }

    private void skip() {
        if (skipAt >= 0) return;
        skipAt = age;
        sound(SoundEvents.AMETHYST_CLUSTER_BREAK, 1.4f, 0.6f);
    }

    private void restoreCamera() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) {
            var p = mc.player;
            p.xo = p.getX(); p.yo = p.getY(); p.zo = p.getZ();
            p.yRotO = p.getYRot(); p.xRotO = p.getXRot();
            mc.setCameraEntity(p);
        }
        cam = null;
    }

    @Override
    public void removed() {
        Minecraft mc = Minecraft.getInstance();
        if (started) {
            mc.options.hideGui = prevHideGui;
            restoreCamera();
            started = false;
        }
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (ClientProxy.SKIP_INTRO.matches(key, scan) || key == GLFW.GLFW_KEY_ESCAPE) {
            skip();
        }
        return true; // остальные клавиши во время заставки ничего не делают
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        return true;
    }

    @Override
    public boolean shouldCloseOnEsc() {
        return false;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    // ------------------------------------------------------------------ камера

    private void placeCamera(int tick, boolean snap) {
        Pose pose = pose(tick);
        if (snap) {
            cam.setPos(pose.pos);
            cam.xo = pose.pos.x; cam.yo = pose.pos.y; cam.zo = pose.pos.z;
            cam.setYRot(pose.yaw); cam.setXRot(pose.pitch);
            cam.yRotO = pose.yaw; cam.xRotO = pose.pitch;
            return;
        }
        cam.xo = cam.getX(); cam.yo = cam.getY(); cam.zo = cam.getZ();
        cam.yRotO = cam.getYRot(); cam.xRotO = cam.getXRot();
        cam.setPos(pose.pos);
        // без скачка через ±180°: кратчайший поворот от прошлого кадра
        cam.setYRot(cam.yRotO + Mth.wrapDegrees(pose.yaw - cam.yRotO));
        cam.setXRot(pose.pitch);
    }

    private record Pose(Vec3 pos, float yaw, float pitch) {}

    private Pose pose(int tick) {
        Minecraft mc = Minecraft.getInstance();
        Vec3 look = rift.add(0, 4.2, 1);
        if (tick <= ORBIT_END) {
            float u = smooth(Mth.clamp((tick - 8) / (float) (ORBIT_END - 8), 0f, 1f));
            // Вся дуга проходит со стороны двора, перед рельефом и стеной.
            double angle = Math.toRadians(Mth.lerp(u, -31, 24));
            double radius = Mth.lerp(u, 19.0, 10.0);
            double height = Mth.lerp(u, 9.0, 3.0);
            Vec3 pos = rift.add(Math.sin(angle) * radius, height, Math.cos(angle) * radius);
            return lookAt(pos, look);
        }

        Pose from = pose(ORBIT_END);
        float u = smooth(Mth.clamp((tick - ORBIT_END) / (float) (SWOOP_END - ORBIT_END), 0f, 1f));
        float yaw = from.yaw + Mth.wrapDegrees(mc.player.getYRot() - from.yaw) * u;
        float pitch = Mth.lerp(u, from.pitch, mc.player.getXRot());
        return new Pose(from.pos, yaw, pitch);
    }

    private static Pose lookAt(Vec3 from, Vec3 to) {
        double dx = to.x - from.x, dy = to.y - from.y, dz = to.z - from.z;
        float yaw = (float) (Mth.atan2(dz, dx) * Mth.RAD_TO_DEG) - 90f;
        float pitch = (float) -(Mth.atan2(dy, Math.sqrt(dx * dx + dz * dz)) * Mth.RAD_TO_DEG);
        return new Pose(from, yaw, pitch);
    }

    private void embers() {
        var level = Minecraft.getInstance().level;
        if (level == null) return;
        RandomSource r = level.random;
        for (int i = 0; i < 4; i++) {
            level.addParticle(ParticleTypes.SOUL_FIRE_FLAME,
                    rift.x + (r.nextDouble() - 0.5) * 0.75, rift.y + r.nextDouble() * 5, rift.z + r.nextDouble(),
                    (r.nextDouble() - 0.5) * 0.15, 0.04 + r.nextDouble() * 0.08, 0.03);
        }
    }

    private static void sound(SoundEvent s, float pitch, float volume) {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(s, pitch, volume));
    }

    private static float ease(float t) {
        t = Mth.clamp(t, 0f, 1f);
        return 1f - (1f - t) * (1f - t);
    }

    private static float smooth(float t) {
        t = Mth.clamp(t, 0f, 1f);
        return t * t * (3f - 2f * t);
    }

    // ------------------------------------------------------------------ картинка

    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float partial) {
        // без затемнения и размытия: под заставкой виден Двор Маски
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float partial) {
        float t = age + partial;
        int w = width, h = height;

        drawRift(g, t, w, h);

        // кинорамка
        float barIn = ease((t - 14) / 10f), barOut = 1f - ease((t - 88) / 8f);
        int bar = Math.round(h * 0.12f * Mth.clamp(Math.min(barIn, barOut), 0f, 1f));
        if (bar > 0) {
            g.fill(0, 0, w, bar, 0xFF000000);
            g.fill(0, h - bar, w, h, 0xFF000000);
            g.fill(0, bar, w, bar + 1, 0x603FE0C8);
            g.fill(0, h - bar - 1, w, h - bar, 0x603FE0C8);
        }

        drawTitle(g, t, w, h);

        // подсказка пропуска
        if (skipAt < 0 && t > 6) {
            float pulse = 0.55f + 0.45f * Mth.sin(t * 0.25f);
            int a = Math.max(8, Math.round(200 * pulse * Math.min(1f, (t - 6) / 8f)));
            Component hint = Component.translatable("razlom.intro.skip", ClientProxy.SKIP_INTRO.getTranslatedKeyMessage());
            int tw = font.width(hint);
            g.drawString(font, hint, w - tw - 10, h - Math.max(bar, 14) / 2 - 4, (a << 24) | 0xE8D9C0, false);
        }

        // Возврат к камере игрока скрыт мягким затемнением: без белой вспышки и чужого кадра.
        float fade = t < 90 ? Mth.clamp((t - 82f) / 8f, 0f, 1f)
                : t < 96 ? 1f : 1f - Mth.clamp((t - 96f) / 4f, 0f, 1f);
        if (skipAt >= 0) fade = Mth.clamp((t - skipAt) / SKIP_FADE, 0f, 1f);
        if (fade > 0.01f) g.fill(0, 0, w, h, Math.round(fade * 255) << 24);
    }

    /** Трещина: чёрный экран раскалывается по зигзагу, половины разъезжаются, края светятся. */
    private void drawRift(GuiGraphics g, float t, int w, int h) {
        if (t >= OPEN_END + 2) return;
        float grow = ease(t / 12f);                       // трещина прорастает от центра
        float open = (float) Math.pow(Mth.clamp((t - 12) / (OPEN_END - 12f), 0f, 1f), 2.2) * (w * 0.62f);
        int cx = w / 2, cy = h / 2;
        RandomSource r = RandomSource.create(seed);
        int band = 4;
        float flicker = 0.75f + 0.25f * Mth.sin(t * 2.7f);
        for (int y = 0; y < h; y += band) {
            float jag = (r.nextFloat() - 0.5f) * 26f + Mth.sin(y * 0.05f) * 18f;
            int xL = Math.round(cx + jag - open), xR = Math.round(cx + jag + open);
            g.fill(0, y, Math.max(0, xL), y + band, 0xFF000000);
            g.fill(Math.min(w, xR), y, w, y + band, 0xFF000000);
            boolean lit = Math.abs(y + band / 2f - cy) < grow * h * 0.55f;
            if (lit) {
                int glow = Math.round(10 + 22 * flicker);
                // внешнее фиолетовое свечение, затем горячее оранжевое ядро по краям разлома
                g.fill(xL - glow, y, xL, y + band, 0x4020C8B4);
                g.fill(xR, y, xR + glow, y + band, 0x4020C8B4);
                g.fill(xL - 4, y, xL, y + band, 0xC03FE0C8);
                g.fill(xR, y, xR + 4, y + band, 0xC03FE0C8);
                if (open < 2f) g.fill(xL - 1, y, xL + 2, y + band, 0xFFC8FFF4);
            }
        }
    }

    /** Спокойный читаемый заголовок без дрожания, цветных дублей и одиночных глитч-кадров. */
    private void drawTitle(GuiGraphics g, float t, int w, int h) {
        float alpha = Math.min(Mth.clamp((t - 32) / 8f, 0, 1), 1 - Mth.clamp((t - 68) / 10f, 0, 1));
        if (alpha < 0.04f) return;
        Component heading = Component.translatable("razlom.intro.title");
        float scale = Math.min(4f, (w - 40f) / Math.max(1, font.width(heading)));
        int color = (Math.max(8, Math.round(alpha * 255)) << 24);
        PoseStack pose = g.pose();
        pose.pushPose();
        pose.translate(w / 2f, h * 0.34f, 0);
        pose.scale(scale, scale, 1f);
        g.drawCenteredString(font, heading, 0, 0, color | 0xFFF1DE);
        pose.popPose();
        int y = Math.round(h * 0.34f + 10 * scale + 10);
        g.drawCenteredString(font, Component.translatable("razlom.intro.subtitle"), w / 2, y, color | 0x3FE0C8);
        g.drawCenteredString(font, Component.translatable("razlom.intro.tagline"), w / 2, y + 13, color | 0xB9C9C6);
    }
}
