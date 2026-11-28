package com.razlom.client;

import com.razlom.net.Messages;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Состояние забега на клиенте: что прислал сервер + локальное предсказание для отзывчивости. */
public final class ClientState {
    public static boolean inRun;
    public static Messages.Tuning tuning = new Messages.Tuning(8, 12, 2, 24, 4, 5f, 6, 80);
    public static Messages.Hud hud = new Messages.Hud(2, 0, 0, false, 0, 0, 0, 0, List.of(), "", 1, com.razlom.run.Run.FLOOR_ROOMS);

    /** Локальные часы клиента в тиках. */
    public static long clientTicks;
    public static long hudReceivedAt;

    // предсказание комбо
    public static int localStep;
    public static long lastStrikeTick = -10_000;
    public static boolean attackBuffered;

    // предсказание рывка
    public static int dashCharges = 2;
    public static int dashTicksLeft;
    public static int dashTotalTicks;
    public static long dashStartTick = -10_000;
    public static Vec3 dashDir = Vec3.ZERO;
    public static float dashSide; // -1..1 для наклона камеры
    public static long localSpecialReadyAt;
    public static boolean localHammerFlying;

    // камера
    public static float shake;

    /** Анимации ударов всех игроков: id сущности → состояние. */
    public record Swing(int step, boolean dashStrike, boolean finisher, long startTick) {}
    public static final Map<Integer, Swing> SWINGS = new HashMap<>();
    public record Guard(long start, int duration) {
        public long end() { return start + duration; }
    }
    public static final Map<Integer, Guard> GUARDS = new HashMap<>();

    public static void guardPose(int entityId, int duration) {
        if (duration > 0) GUARDS.put(entityId, new Guard(clientTicks, duration));
        else GUARDS.remove(entityId);
    }

    public static boolean guarding(int entityId) {
        Guard guard = GUARDS.get(entityId);
        return guard != null && clientTicks < guard.end();
    }

    public static void reset() {
        inRun = false;
        localStep = 0;
        lastStrikeTick = -10_000;
        attackBuffered = false;
        dashTicksLeft = 0;
        dashCharges = tuning.dashCharges();
        localHammerFlying = false;
        localSpecialReadyAt = 0;
        shake = 0;
        SWINGS.clear();
        GUARDS.clear();
        hud = new Messages.Hud(tuning.dashCharges(), 0, 0, false, 0, 0, 0, 0, List.of(), "", 1, com.razlom.run.Run.FLOOR_ROOMS);
    }

    public static boolean hammerFlying() {
        return localHammerFlying || hud.hammerFlying();
    }

    public static int specialReadyIn() {
        int fromServer = (int) Math.max(0, hud.specialReadyIn() - (clientTicks - hudReceivedAt));
        int local = (int) Math.max(0, localSpecialReadyAt - clientTicks);
        return Math.max(fromServer, local);
    }

    private ClientState() {}
}
