package com.razlom.client.fx;

import com.razlom.client.ClientState;
import com.razlom.client.RazlomClientConfig;
import com.razlom.combat.AttackShape;
import com.razlom.combat.CombatState;
import com.razlom.entity.BoonOrb;
import com.razlom.entity.RiftEnemy;
import com.razlom.net.Messages;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Все частицы мода рисует клиент (количество — по клиентскому конфигу).
 * Телеграфы рисуются по точкам той же фигуры, которой сервер проверяет попадание.
 */
public final class FxRenderer {
    public record ActiveTelegraph(int sourceId, byte style, int duration, long start, AttackShape shape, List<Vec3> points) {
        public float progress(float partial) {
            return Mth.clamp((ClientState.clientTicks - start + partial) / Math.max(1f, duration), 0f, 1f);
        }

        public Vec3 center() {
            return shape.center();
        }
    }

    private record Timed(Vec3 a, Vec3 b, long until, byte kind) {}

    private static final List<ActiveTelegraph> TELEGRAPHS = new ArrayList<>();
    private static final List<Timed> TIMED = new ArrayList<>();

    private static final DustParticleOptions SPARK = new DustParticleOptions(new Vector3f(1.0f, 0.55f, 0.1f), 0.9f);
    private static final DustParticleOptions SPARK_HOT = new DustParticleOptions(new Vector3f(1.0f, 0.2f, 0.05f), 1.1f);
    private static final DustParticleOptions RUNE = new DustParticleOptions(new Vector3f(0.55f, 0.35f, 1.0f), 1.0f);
    private static final DustParticleOptions RUNE_HOT = new DustParticleOptions(new Vector3f(0.9f, 0.8f, 1.0f), 1.2f);
    private static final DustParticleOptions ARC = new DustParticleOptions(new Vector3f(1.0f, 0.9f, 0.7f), 0.8f);
    private static final DustParticleOptions RIFT = new DustParticleOptions(new Vector3f(0.25f, 0.88f, 0.78f), 1.0f);
    private static final DustParticleOptions DASH = new DustParticleOptions(new Vector3f(0.7f, 0.9f, 1.0f), 1.0f);

    public static List<ActiveTelegraph> telegraphs() {
        return TELEGRAPHS;
    }

    public static void clear() {
        TELEGRAPHS.clear();
        TIMED.clear();
    }

    private static double density() {
        return RazlomClientConfig.PARTICLES.get();
    }

    private static ClientLevel level() {
        return Minecraft.getInstance().level;
    }

    private static void add(ParticleOptions p, double x, double y, double z, double vx, double vy, double vz) {
        ClientLevel l = level();
        if (l != null) l.addParticle(p, x, y, z, vx, vy, vz);
    }

    /** Рисовать ли очередную частицу с учётом плотности (дробная часть — вероятность). */
    private static int count(double base) {
        double v = base * density();
        int n = (int) v;
        if (Minecraft.getInstance().level != null && Minecraft.getInstance().level.random.nextDouble() < v - n) n++;
        return n;
    }

    // ---------------------------------------------------------------- входящие сообщения

    public static void addTelegraph(Messages.Telegraph m) {
        List<Vec3> pts = m.shape().telegraphPoints(m.style() == Messages.STYLE_SPARKS ? 0.35 : 0.45);
        TELEGRAPHS.add(new ActiveTelegraph(m.sourceId(), m.style(), m.duration(), ClientState.clientTicks, m.shape(), pts));
    }

    public static void onFx(Messages.Fx m) {
        ClientLevel l = level();
        if (l == null) return;
        RandomSource r = l.random;
        switch (m.kind()) {
            case Messages.FX_GUARD_POSE -> ClientState.guardPose((int) m.x(), (int) m.param());
            case Messages.FX_SHAKE -> ClientState.shake = Math.max(ClientState.shake, m.param());
            case Messages.FX_TELEGRAPH_DELAY -> {
                int id = (int) m.x();
                long add = (long) m.param();
                TELEGRAPHS.replaceAll(t -> t.sourceId() == id
                        ? new ActiveTelegraph(t.sourceId(), t.style(), t.duration(), t.start() + add, t.shape(), t.points()) : t);
                if (l.getEntity(id) instanceof RiftEnemy enemy) enemy.core().clientPhaseStart += (int) add;
            }
            case Messages.FX_SLAM -> {
                float radius = m.param();
                int n = count(36);
                for (int i = 0; i < n; i++) {
                    double a = 2 * Math.PI * i / Math.max(1, n);
                    double c = Math.cos(a), s = Math.sin(a);
                    add(ParticleTypes.CLOUD, m.x() + c * 0.6, m.y() + 0.15, m.z() + s * 0.6, c * radius * 0.11, 0.02, s * radius * 0.11);
                    if (i % 2 == 0) add(ParticleTypes.FLAME, m.x() + c * radius, m.y() + 0.1, m.z() + s * radius, 0, 0.05, 0);
                }
                add(ParticleTypes.EXPLOSION, m.x(), m.y() + 0.3, m.z(), 0, 0, 0);
            }
            case Messages.FX_LIGHTNING -> {
                Vec3 a = new Vec3(m.x(), m.y(), m.z()), b = new Vec3(m.x2(), m.y2(), m.z2());
                int segs = 10;
                Vec3 prev = a;
                for (int i = 1; i <= segs; i++) {
                    double t = (double) i / segs;
                    Vec3 next = a.lerp(b, t).add(i == segs ? Vec3.ZERO : new Vec3((r.nextDouble() - 0.5) * 1.2, 0, (r.nextDouble() - 0.5) * 1.2));
                    int steps = Math.max(1, count(6));
                    for (int k = 0; k < steps; k++) {
                        Vec3 p = prev.lerp(next, k / (double) steps);
                        add(ParticleTypes.ELECTRIC_SPARK, p.x, p.y, p.z, 0, 0, 0);
                        if (k % 2 == 0) add(ParticleTypes.END_ROD, p.x, p.y, p.z, 0, 0, 0);
                    }
                    prev = next;
                }
                add(ParticleTypes.FLASH, b.x, b.y + 0.5, b.z, 0, 0, 0);
            }
            case Messages.FX_FIRE_TRAIL -> TIMED.add(new Timed(new Vec3(m.x(), m.y(), m.z()), new Vec3(m.x2(), m.y2(), m.z2()),
                    ClientState.clientTicks + (long) m.param(), Messages.FX_FIRE_TRAIL));
            case Messages.FX_SPAWN -> TIMED.add(new Timed(new Vec3(m.x(), m.y(), m.z()), Vec3.ZERO,
                    ClientState.clientTicks + Math.max(1, (long) m.param()), Messages.FX_SPAWN));
            case Messages.FX_BURST -> {
                int n = count(24);
                for (int i = 0; i < n; i++) {
                    double a = r.nextDouble() * Math.PI * 2, d = r.nextDouble() * m.param();
                    add(RUNE_HOT, m.x() + Math.cos(a) * d, m.y() + 0.2, m.z() + Math.sin(a) * d, 0, 0.1, 0);
                    add(ParticleTypes.ELECTRIC_SPARK, m.x() + Math.cos(a) * d, m.y() + 0.3, m.z() + Math.sin(a) * d, 0, 0.2, 0);
                }
                add(ParticleTypes.EXPLOSION, m.x(), m.y() + 0.4, m.z(), 0, 0, 0);
            }
            case Messages.FX_SHIELD -> {
                for (int i = 0; i < count(10); i++) {
                    add(ParticleTypes.CRIT, m.x(), m.y(), m.z(), (r.nextDouble() - 0.5) * 0.6, r.nextDouble() * 0.3, (r.nextDouble() - 0.5) * 0.6);
                }
            }
            case Messages.FX_TELEPORT -> {
                for (int i = 0; i < count(20); i++) {
                    add(RIFT, m.x() + r.nextGaussian() * 0.3, m.y() + r.nextDouble() * 2, m.z() + r.nextGaussian() * 0.3, 0, 0, 0);
                    add(RIFT, m.x2() + r.nextGaussian() * 0.3, m.y2() + r.nextDouble() * 2, m.z2() + r.nextGaussian() * 0.3, 0, 0, 0);
                }
            }
            default -> {}
        }
    }

    /** Дуга частиц по траектории удара. */
    public static void onStrike(Messages.Strike m) {
        ClientLevel l = level();
        if (l == null || m.step() == CombatState.STEP_THROW) return;
        Entity e = l.getEntity(m.entityId());
        if (e == null || m.finisher()) return;
        double yaw = Math.toRadians(m.yaw());
        double half = Math.toRadians(60);
        int n = count(16);
        boolean leftToRight = m.step() == 1;
        for (int i = 0; i < n; i++) {
            double t = (double) i / Math.max(1, n - 1);
            double a = yaw + (leftToRight ? -half + 2 * half * t : half - 2 * half * t);
            double rr = 2.4;
            double x = e.getX() - Math.sin(a) * rr, z = e.getZ() + Math.cos(a) * rr;
            double y = e.getY() + 1.0 + (m.step() == 0 ? 0.3 - 0.3 * t : -0.1 + 0.3 * t);
            add(ARC, x, y, z, 0, 0, 0);
            if (m.dashStrike()) add(ParticleTypes.ELECTRIC_SPARK, x, y, z, 0, 0, 0);
        }
        add(ParticleTypes.SWEEP_ATTACK, e.getX() - Math.sin(yaw) * 1.8, e.getY() + 1.0, e.getZ() + Math.cos(yaw) * 1.8, 0, 0, 0);
    }

    public static void dashTrail(LocalPlayer p) {
        for (int i = 0; i < count(4); i++) {
            add(DASH, p.getX() + (p.getRandom().nextDouble() - 0.5) * 0.5, p.getY() + 0.2 + p.getRandom().nextDouble() * 1.4,
                    p.getZ() + (p.getRandom().nextDouble() - 0.5) * 0.5, 0, 0, 0);
        }
        add(ParticleTypes.CLOUD, p.getX(), p.getY() + 0.1, p.getZ(), 0, 0.01, 0);
    }

    // ---------------------------------------------------------------- тик

    public static void tick() {
        ClientLevel l = level();
        if (l == null) return;
        long now = ClientState.clientTicks;
        RandomSource r = l.random;

        Iterator<ActiveTelegraph> it = TELEGRAPHS.iterator();
        while (it.hasNext()) {
            ActiveTelegraph t = it.next();
            float prog = t.progress(0);
            if (prog >= 1f) { it.remove(); continue; }
            drawTelegraph(t, prog, r);
        }

        Iterator<Timed> ti = TIMED.iterator();
        while (ti.hasNext()) {
            Timed t = ti.next();
            if (now > t.until) { ti.remove(); continue; }
            if (t.kind == Messages.FX_FIRE_TRAIL) {
                for (int i = 0; i < count(2); i++) {
                    Vec3 p = t.a.lerp(t.b, r.nextDouble());
                    add(ParticleTypes.FLAME, p.x + (r.nextDouble() - 0.5) * 0.6, p.y + 0.1, p.z + (r.nextDouble() - 0.5) * 0.6, 0, 0.02, 0);
                }
                if (r.nextInt(4) == 0) add(ParticleTypes.SMOKE, t.a.x, t.a.y + 0.2, t.a.z, 0, 0.03, 0);
            } else if (t.kind == Messages.FX_SPAWN) {
                for (int i = 0; i < count(4); i++) {
                    double a = r.nextDouble() * Math.PI * 2;
                    add(RIFT, t.a.x + Math.cos(a) * 0.6, t.a.y + r.nextDouble() * 1.8, t.a.z + Math.sin(a) * 0.6,
                            -Math.cos(a) * 0.4, -0.2, -Math.sin(a) * 0.4);
                }
                if (r.nextInt(2) == 0) add(ParticleTypes.SOUL_FIRE_FLAME, t.a.x, t.a.y + 0.1, t.a.z, 0, 0.05, 0);
            }
        }

        // статусы врагов и сферы даров рядом с игроком
        LocalPlayer p = Minecraft.getInstance().player;
        if (p != null && now % 2 == 0) {
            for (Entity e : l.getEntities(p, new AABB(p.blockPosition()).inflate(32))) {
                if (e instanceof RiftEnemy enemy) {
                    int burn = enemy.core().clientBurn();
                    for (int i = 0; i < count(burn * 0.4); i++) {
                        add(ParticleTypes.FLAME, e.getX() + (r.nextDouble() - 0.5) * e.getBbWidth(), e.getY() + r.nextDouble() * e.getBbHeight(),
                                e.getZ() + (r.nextDouble() - 0.5) * e.getBbWidth(), 0, 0.02, 0);
                    }
                    int charge = enemy.core().clientCharge();
                    for (int i = 0; i < count(charge * 0.5); i++) {
                        add(ParticleTypes.ELECTRIC_SPARK, e.getX() + (r.nextDouble() - 0.5) * e.getBbWidth(), e.getY() + r.nextDouble() * e.getBbHeight(),
                                e.getZ() + (r.nextDouble() - 0.5) * e.getBbWidth(), 0, 0, 0);
                    }
                } else if (e instanceof BoonOrb) {
                    for (int i = 0; i < count(2); i++) {
                        double a = r.nextDouble() * Math.PI * 2;
                        add(r.nextBoolean() ? ParticleTypes.FLAME : ParticleTypes.ELECTRIC_SPARK, e.getX() + Math.cos(a) * 0.7,
                                e.getY() + r.nextDouble() * 1.2, e.getZ() + Math.sin(a) * 0.7, 0, 0.02, 0);
                    }
                }
            }
        }
    }

    private static void drawTelegraph(ActiveTelegraph t, float prog, RandomSource r) {
        boolean hot = prog > 0.7f;
        ParticleOptions outline, fill;
        switch (t.style) {
            case Messages.STYLE_FIRE -> { outline = ParticleTypes.FLAME; fill = hot ? ParticleTypes.LAVA : ParticleTypes.SMALL_FLAME; }
            case Messages.STYLE_MEMORY -> { outline = ParticleTypes.SOUL_FIRE_FLAME; fill = ParticleTypes.SOUL; }
            case Messages.STYLE_WARD -> { outline = ParticleTypes.HAPPY_VILLAGER; fill = ParticleTypes.HAPPY_VILLAGER; }
            case Messages.STYLE_RUNE -> { outline = hot ? RUNE_HOT : RUNE; fill = ParticleTypes.ENCHANT; }
            default -> { outline = hot ? SPARK_HOT : SPARK; fill = ParticleTypes.SMALL_FLAME; }
        }
        // контур/линия: каждый тик — часть точек, чтобы фигура читалась непрерывно
        int per = Math.max(1, (int) Math.ceil(t.points.size() * 0.35 * density()));
        for (int i = 0; i < per; i++) {
            Vec3 p = t.points.get(r.nextInt(t.points.size()));
            add(outline, p.x, p.y, p.z, 0, 0, 0);
        }
        // «заливка» растёт к концу замаха — видно, сколько осталось до удара
        if (t.shape instanceof AttackShape.Circle c) {
            double rr = c.radius() * prog;
            int n = count(8 + 10 * prog);
            for (int i = 0; i < n; i++) {
                double a = r.nextDouble() * Math.PI * 2;
                add(fill, c.x() + Math.cos(a) * rr, c.y() + 0.12, c.z() + Math.sin(a) * rr, 0, 0.01, 0);
            }
        } else if (t.shape instanceof AttackShape.Line ln) {
            int n = count(4);
            for (int i = 0; i < n; i++) {
                double tt = r.nextDouble() * prog;
                add(fill, ln.sx() + (ln.ex() - ln.sx()) * tt, ln.y() + 0.12, ln.sz() + (ln.ez() - ln.sz()) * tt, 0, 0.01, 0);
            }
        } else if (t.shape instanceof AttackShape.Rect rect) {
            Vec3 center = rect.center();
            for (int i = 0, n = count(4 + 12 * prog); i < n; i++) {
                double x = Mth.lerp(prog * r.nextDouble(), center.x, r.nextBoolean() ? rect.minX() : rect.maxX());
                double z = Mth.lerp(prog * r.nextDouble(), center.z, r.nextBoolean() ? rect.minZ() : rect.maxZ());
                add(fill, x, rect.y() + 0.12, z, 0, 0.02, 0);
            }
        }
        if (t.style == Messages.STYLE_RUNE && r.nextInt(3) == 0 && t.shape instanceof AttackShape.Circle c) {
            add(ParticleTypes.ENCHANT, c.x(), c.y() + 1.5, c.z(), 0, -1, 0);
        }
    }

    private FxRenderer() {}
}
