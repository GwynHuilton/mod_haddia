package com.razlom.client;

import com.razlom.combat.CombatState;
import com.razlom.item.HammerItem;
import com.razlom.net.Messages;
import com.razlom.net.Net;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * Ввод в забеге. Клиент только передаёт намерения и сразу проигрывает анимацию (предсказание);
 * решения о попаданиях, кулдаунах и зарядах принимает сервер.
 */
public final class ClientCombat {

    /** ЛКМ: удар комбо. Нажатие чуть раньше минимального интервала запоминается (как на сервере). */
    public static void tryAttack(boolean fromHold) {
        if (ClientState.hammerFlying()) return;
        long now = ClientState.clientTicks;
        long since = now - ClientState.lastStrikeTick;
        int min = ClientState.tuning.minInterval();
        if (since >= min) {
            Net.toServer(new Messages.Attack());
            localStrike(now);
        } else if (!fromHold && since >= min - CombatState.BUFFER_TICKS && !ClientState.attackBuffered) {
            Net.toServer(new Messages.Attack());
            ClientState.attackBuffered = true;
        }
    }

    /** Тик: выполнить запомненный удар, когда наступит его время. */
    public static void tick() {
        if (ClientState.attackBuffered && ClientState.clientTicks - ClientState.lastStrikeTick >= ClientState.tuning.minInterval()) {
            ClientState.attackBuffered = false;
            localStrike(ClientState.clientTicks);
        }
    }

    private static void localStrike(long now) {
        long since = now - ClientState.lastStrikeTick;
        int tol = 2;
        int step = since > ClientState.tuning.window() + tol ? 0 : ClientState.localStep;
        boolean dashStrike = now - ClientState.dashStartTick <= ClientState.tuning.dashTicks() + ClientState.tuning.dashStrikeWindow();
        ClientState.lastStrikeTick = now;
        ClientState.localStep = (step + 1) % 3;
        LocalPlayer p = Minecraft.getInstance().player;
        if (p == null) return;
        if (p.getMainHandItem().getItem() instanceof HammerItem) {
            ClientState.SWINGS.put(p.getId(), new ClientState.Swing(step, dashStrike, step == 2, now));
        } else p.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
    }

    /** ПКМ: особая атака (бросок молота). */
    public static void trySpecial() {
        LocalPlayer p = Minecraft.getInstance().player;
        if (p == null || ClientState.hammerFlying() || ClientState.specialReadyIn() > 0) return;
        Net.toServer(new Messages.Special(p.getYRot()));
        if (!(p.getMainHandItem().getItem() instanceof HammerItem)) {
            ClientState.localSpecialReadyAt = ClientState.clientTicks + 6;
            p.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
            return;
        }
        ClientState.localHammerFlying = true;
        ClientState.localSpecialReadyAt = ClientState.clientTicks + ClientState.tuning.throwCooldown();
        ClientState.attackBuffered = false;
        ClientState.lastStrikeTick = ClientState.clientTicks;
        ClientState.SWINGS.put(p.getId(), new ClientState.Swing(CombatState.STEP_THROW, false, false, ClientState.clientTicks));
    }

    /** Ctrl: рывок. Клиент двигает игрока сразу; сервер проверяет заряд и стены и при нарушении возвращает назад. */
    public static void tryDash() {
        LocalPlayer p = Minecraft.getInstance().player;
        if (p == null || ClientState.dashTicksLeft > 0 || ClientState.dashCharges <= 0) return;
        float left = p.input.leftImpulse, fwd = p.input.forwardImpulse;
        Vec3 dir;
        float side = 0;
        if (Math.abs(left) < 0.01f && Math.abs(fwd) < 0.01f) {
            dir = Vec3.directionFromRotation(0, p.getYRot());
        } else {
            float yaw = p.getYRot() * Mth.DEG_TO_RAD;
            double x = left * Mth.cos(yaw) - fwd * Mth.sin(yaw);
            double z = fwd * Mth.cos(yaw) + left * Mth.sin(yaw);
            dir = new Vec3(x, 0, z).normalize();
            side = Mth.clamp(left, -1, 1) * (Math.abs(fwd) > 0.01f ? 0.5f : 1f);
        }
        ClientState.dashDir = dir;
        ClientState.dashSide = side;
        ClientState.dashTotalTicks = ClientState.tuning.dashTicks();
        ClientState.dashTicksLeft = ClientState.dashTotalTicks;
        ClientState.dashStartTick = ClientState.clientTicks;
        ClientState.dashCharges--;
        Net.toServer(new Messages.Dash((float) dir.x, (float) dir.z));
    }

    /** Движение рывка: вызывается в начале клиентского тика, до движения игрока. */
    public static void applyDashMotion(LocalPlayer p) {
        if (ClientState.dashTicksLeft > 0) {
            double speed = ClientState.tuning.dashDistance() / Math.max(1, ClientState.dashTotalTicks);
            Vec3 v = p.getDeltaMovement();
            p.setDeltaMovement(ClientState.dashDir.x * speed, Math.min(v.y, 0.0), ClientState.dashDir.z * speed);
            ClientState.dashTicksLeft--;
            if (ClientState.dashTicksLeft == 0) ClientState.dashTicksLeft = -1; // в следующем тике гасим скорость
        } else if (ClientState.dashTicksLeft == -1) {
            Vec3 v = p.getDeltaMovement();
            p.setDeltaMovement(v.x * 0.1, v.y, v.z * 0.1);
            ClientState.dashTicksLeft = 0;
        }
    }

    public static boolean dashing() {
        return ClientState.dashTicksLeft != 0;
    }

    /** Подтверждение удара от сервера: для себя — поправка шага, для других — анимация. */
    public static void onServerStrike(Messages.Strike m) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && m.entityId() == mc.player.getId()) {
            if (m.step() >= 0) ClientState.localStep = (m.step() + 1) % 3;
        } else {
            ClientState.SWINGS.put(m.entityId(), new ClientState.Swing(m.step(), m.dashStrike(), m.finisher(), ClientState.clientTicks));
        }
        com.razlom.client.fx.FxRenderer.onStrike(m);
    }

    private ClientCombat() {}
}
