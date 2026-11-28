package com.razlom.run;

import com.razlom.Razlom;
import com.razlom.RazlomConfig;
import com.razlom.combat.CombatState;
import com.razlom.net.Messages;
import com.razlom.net.Net;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/** Все забеги сервера. Участки сетки с шагом 512 блоков, далеко от хаба. */
public final class RunManager {
    public enum EndReason { DEATH, VICTORY, LOGOUT, SERVER }

    private static final Map<UUID, Run> BY_PLAYER = new HashMap<>();
    private static final Map<Long, Run> BY_ID = new HashMap<>();
    private static final Map<UUID, RunTelemetry.Summary> LAST_TELEMETRY = new HashMap<>();
    private static final List<BlockClearJob> CLEAR_JOBS = new ArrayList<>();

    @Nullable
    public static Run get(ServerPlayer p) {
        return BY_PLAYER.get(p.getUUID());
    }

    @Nullable
    public static Run byId(long id) {
        return BY_ID.get(id);
    }

    public static boolean isActive(long id) {
        return BY_ID.containsKey(id);
    }

    public static int activeCount() {
        return BY_ID.size();
    }

    public static int pendingClears() {
        return CLEAR_JOBS.size();
    }

    public static void reset() {
        BY_PLAYER.clear();
        BY_ID.clear();
        LAST_TELEMETRY.clear();
        CLEAR_JOBS.clear();
    }

    public static BlockPos slotCenter(int slot) {
        int step = RazlomConfig.GRID_STEP.get();
        int off = RazlomConfig.GRID_OFFSET.get();
        return new BlockPos(off + (slot % 32) * step, RazlomConfig.ARENA_Y.get(), off + (slot / 32) * step);
    }

    private static int freeSlot(MinecraftServer server) {
        Set<Integer> busy = new HashSet<>();
        for (Run r : BY_ID.values()) busy.add(r.slot);
        for (BlockClearJob j : CLEAR_JOBS) busy.add(j.slot);
        int s = 0;
        while (busy.contains(s)) s++;
        return s;
    }

    /**
     * Портал в хабе: начать забег. Только в мире типа «Разлом»: в обычном мире арена
     * перезаписала бы чужие блоки, поэтому там забег не начинается.
     */
    @Nullable
    public static Run startRun(ServerPlayer p) {
        if (get(p) != null) return get(p);
        if (!HubManager.isRazlomWorld(p.server)) {
            p.displayClientMessage(Component.translatable("razlom.msg.wrong_world").withStyle(ChatFormatting.RED), true);
            return null;
        }
        return startRun(p, null, true);
    }

    /** Без проверки типа мира — только для автотестов (мир GameTest не «Разлом»). */
    @Nullable
    public static Run startRunUnchecked(ServerPlayer p) {
        return startRunUnchecked(p, null);
    }

    /** forced != null — забег сразу в этой раскладке (команда /razlom room). */
    @Nullable
    public static Run startRunUnchecked(ServerPlayer p, @Nullable RoomLayout forced) {
        return startRun(p, forced, false);
    }

    static Run startRun(ServerPlayer p, @Nullable RoomLayout forced, boolean chooseBranch) {
        if (get(p) != null) return get(p);
        MinecraftServer server = p.server;
        ServerLevel level = server.overworld();
        int slot = freeSlot(server);
        BlockPos center = slotCenter(slot);
        List<RoomLayout> layouts = RoomLayout.Loader.starts();
        RoomLayout layout = forced != null ? forced : layouts.isEmpty() ? RoomLayout.Loader.fallback() : layouts.get(level.getRandom().nextInt(layouts.size()));

        if (layout.extra().mirror() && level.getRandom().nextBoolean()) layout = layout.mirrored();

        long id;
        do {
            id = ThreadLocalRandom.current().nextLong(1, Long.MAX_VALUE);
        } while (BY_ID.containsKey(id));
        Run run = new Run(server, id, p, slot, center, layout);
        if (chooseBranch) run.prepareClass(p);

        // чанки держатся загруженными только во время забега
        for (ChunkPos c : BlockClearJob.chunksOf(run.arenaFull())) level.setChunkForced(c.x, c.z, true);
        RunData data = RunData.get(server);
        data.dirtySlots.put(slot, run.arenaFull());
        data.setDirty();
        ArenaBuilder.build(level, center, layout);

        BY_ID.put(id, run);
        BY_PLAYER.put(p.getUUID(), run);

        PlayerStash.enterRun(p);
        if (chooseBranch) run.combatClass().equip(p, run);
        Vec3 e = run.entryPos();
        p.teleportTo(level, e.x, e.y, e.z, 180f, 0f);
        p.fallDistance = 0;
        p.setDeltaMovement(Vec3.ZERO);
        Net.toPlayer(p, new Messages.RunState(true, run.combat().runTuning()));
        run.begin(p);
        run.sendHud(p);
        Razlom.LOG.info("Razlom: run {} started by {} in grid slot {} ({})", id, p.getGameProfile().getName(), slot, layout.id());
        return run;
    }

    /**
     * Выход из зачищенной комнаты через дверь door: следующая раскладка из "next" (не та же, если есть выбор)
     * строится на новом участке сетки, игрок переносится к её входу, старый участок очищается.
     * Нет "next" или этаж кончился — победа.
     */
    public static void advance(Run run, int door) {
        ServerPlayer p = run.player();
        if (p == null || !BY_ID.containsKey(run.id()) || run.promptLoot(p)) return;
        if (run.finalExit()) {
            endRun(run, EndReason.VICTORY);
            return;
        }
        ServerLevel level = run.level();
        Run.Door via = run.door(door);
        RoomLayout layout = via == null || via.destination() == null ? null : RoomLayout.Loader.get(via.destination());
        if (layout == null) {
            String cur = run.layout().id();
            List<RoomLayout> pool = run.layout().extra().next().stream().map(RoomLayout.Loader::get)
                    .filter(java.util.Objects::nonNull).toList();
            if (pool.size() > 1 && pool.stream().anyMatch(l -> !l.id().equals(cur)))
                pool = pool.stream().filter(l -> !l.id().equals(cur)).toList();
            if (pool.isEmpty()) {
                Razlom.LOG.warn("Razlom: no next room for {} ({}), ending run", cur, run.layout().extra().next());
                endRun(run, EndReason.VICTORY);
                return;
            }
            layout = pool.get(level.getRandom().nextInt(pool.size()));
        }
        if (layout.extra().mirror() && level.getRandom().nextBoolean()) layout = layout.mirrored();

        int oldSlot = run.slot;
        AABB oldBox = run.arenaFull();
        run.removeEntities();
        int slot = freeSlot(p.server); // старый участок ещё занят забегом — получим другой
        BlockPos center = slotCenter(slot);
        AABB box = ArenaBuilder.fullBox(center, layout);
        for (ChunkPos c : BlockClearJob.chunksOf(box)) level.setChunkForced(c.x, c.z, true);
        RunData data = RunData.get(p.server);
        data.dirtySlots.put(slot, box);
        data.setDirty();
        ArenaBuilder.build(level, center, layout);
        run.enterRoom(slot, center, layout, via);
        CLEAR_JOBS.add(new BlockClearJob(level, oldSlot, oldBox));

        Vec3 e = run.entryPos();
        p.teleportTo(level, e.x, e.y, e.z, 180f, 0f);
        p.fallDistance = 0;
        p.setDeltaMovement(Vec3.ZERO);
        run.begin(p);
        run.sendHud(p);
        Razlom.LOG.info("Razlom: run {} -> room {} ({}), door {}", run.id(), run.stats().rooms, layout.id(), via);
    }

    static RunTelemetry.Summary telemetryFor(ServerPlayer player) {
        Run run = get(player);
        return run == null ? LAST_TELEMETRY.get(player.getUUID()) : run.telemetry().snapshot();
    }

    public static void endRun(Run run, EndReason reason) {
        if (BY_ID.remove(run.id()) == null) return;
        BY_PLAYER.remove(run.playerId());
        run.removeEntities();
        ServerLevel level = run.level();
        CLEAR_JOBS.add(new BlockClearJob(level, run.slot, run.arenaFull()));

        ServerPlayer p = run.player();
        run.telemetry().finish(reason, p != null && Net.isFake(p));
        LAST_TELEMETRY.put(run.playerId(), run.telemetry().snapshot());
        if (p != null) {
            // щиты даров живут только в забеге
            var cap = p.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_ABSORPTION);
            if (cap != null) cap.setBaseValue(0);
            p.setAbsorptionAmount(0);
            PlayerStash.leaveRun(p);
            HubManager.sendToHub(p);
            Net.toPlayer(p, new Messages.RunState(false, CombatState.tuning()));
            if (reason != EndReason.LOGOUT && reason != EndReason.SERVER) {
                Run.Stats s = run.stats();
                int seconds = (int) ((level.getGameTime() - s.startTick) / 20);
                Net.toPlayer(p, new Messages.Summary(reason == EndReason.VICTORY, seconds, s.rooms, s.kills, s.gold, s.embers, s.ingots));
                p.displayClientMessage(Component.translatable(reason == EndReason.VICTORY ? "razlom.msg.victory" : "razlom.msg.defeat")
                        .withStyle(reason == EndReason.VICTORY ? ChatFormatting.GOLD : ChatFormatting.RED), false);
            }
        }
        Razlom.LOG.info("Razlom: run {} ended ({})", run.id(), reason);
    }

    public static void tick(MinecraftServer server) {
        for (Run run : new ArrayList<>(BY_ID.values())) {
            ServerPlayer p = run.player();
            if (p == null) {
                endRun(run, EndReason.LOGOUT);
                continue;
            }
            run.tick();
        }
        if (!CLEAR_JOBS.isEmpty()) {
            int budget = RazlomConfig.CLEAR_BLOCKS_PER_TICK.get();
            BlockClearJob job = CLEAR_JOBS.get(0);
            if (job.tick(budget)) {
                CLEAR_JOBS.remove(0);
                RunData data = RunData.get(server);
                if (!isSlotActive(job.slot)) {
                    data.dirtySlots.remove(job.slot);
                    data.setDirty();
                }
            }
        }
    }

    private static boolean isSlotActive(int slot) {
        for (Run r : BY_ID.values()) if (r.slot == slot) return true;
        return false;
    }

    /** Запуск сервера: все незавершённые забеги очищаются. */
    public static void cleanupStale(MinecraftServer server) {
        RunData data = RunData.get(server);
        if (data.dirtySlots.isEmpty()) return;
        Razlom.LOG.info("Razlom: clearing {} unfinished run(s) from last session", data.dirtySlots.size());
        for (Map.Entry<Integer, AABB> e : data.dirtySlots.entrySet()) {
            CLEAR_JOBS.add(new BlockClearJob(server.overworld(), e.getKey(), e.getValue()));
        }
    }

    /** Остановка сервера: доделать очистку сразу. */
    public static void shutdown(MinecraftServer server) {
        for (Run run : new ArrayList<>(BY_ID.values())) endRun(run, EndReason.SERVER);
        RunData data = RunData.get(server);
        for (BlockClearJob j : CLEAR_JOBS) {
            j.finishNow();
            data.dirtySlots.remove(j.slot);
        }
        data.setDirty();
        CLEAR_JOBS.clear();
    }

    private RunManager() {}
}
