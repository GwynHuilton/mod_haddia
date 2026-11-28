package com.razlom.run;

import com.google.gson.JsonParser;
import com.razlom.Razlom;
import com.razlom.combat.AttackShape;
import com.razlom.combat.Damage;
import com.razlom.net.Messages;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(Razlom.MODID)
@PrefixGameTestTemplate(false)
public final class RunTelemetryTests {
    @GameTest(template = "empty", timeoutTicks = 1900, batch = "telemetry_full_run")
    public static void recordsSixRoomDebugRun(GameTestHelper h) {
        ServerPlayer player = h.makeMockServerPlayerInLevel();
        player.setGameMode(GameType.SURVIVAL);
        player.getAbilities().invulnerable = true;
        Run run = RunManager.startRunUnchecked(player, RoomLayout.Loader.get("razlom:arena_01"));
        run.telemetry().markGameTest();
        Pilot pilot = new Pilot(h, player, run);
        h.startSequence().thenWaitUntil(() -> {
            if (RunManager.get(player) != null) pilot.tick();
            h.assertTrue(run.telemetry().file() != null, "ждём JSON полного забега");
        }).thenExecute(() -> {
            var report = run.telemetry().report();
            h.assertTrue("victory".equals(report.outcome()) && report.roomsCleared() == 6 && report.rooms().size() == 6,
                    "шесть комнат и результат victory");
            h.assertTrue(report.boonMenuTicks() > 0 && report.combatTicks() > 0 && report.combatFraction() > 0, "замер времени");
            var first = report.rooms().getFirst();
            h.assertTrue(first.damageDealt() > 0 && first.damagePerCombatSecond() > 0
                    && first.environmentKills() >= 1 && first.damageTaken() > 0, "замер урона и убийств окружением");
            h.assertTrue(first.playerUsesByWave().get(1).get("conduit") == 1
                    && first.environmentTriggersByWave().get(1).get("conduit") == 1, "запуск броском и импульс отдельно");
            for (var room : report.rooms()) {
                h.assertTrue(room.playerUsesByWave().size() == pilot.plannedWaves.get(room.number() - 1),
                        "действие с окружением в каждой волне комнаты " + room.number());
            }
            h.assertTrue(first.damageBySource().keySet().stream().anyMatch(key -> key.startsWith("razlom:")), "входящий урон с источником");
            try {
                var json = JsonParser.parseString(Files.readString(run.telemetry().file())).getAsJsonObject();
                h.assertTrue(json.get("roomsCleared").getAsInt() == 6 && "gametest".equals(json.get("mode").getAsString()),
                        "файл отделяет автопрогон от истории игрока");
                h.assertTrue(run.level().getServer().getCommands().getDispatcher()
                        .execute("razlom stats", player.createCommandSourceStack().withPermission(0)) == 1, "сводка доступна игроку");
            } catch (java.io.IOException | com.mojang.brigadier.exceptions.CommandSyntaxException ex) {
                throw new IllegalStateException(ex);
            }
        }).thenSucceed();
    }

    private static final class Pilot {
        final GameTestHelper h;
        final ServerPlayer player;
        final Run run;
        int lastRevision = -1;
        long menuAt;
        int room;
        int wave = -1;
        long attackAt;
        Mob signalTarget;
        final List<Integer> plannedWaves = new ArrayList<>();
        final Set<BlockPos> used = new HashSet<>();

        Pilot(GameTestHelper h, ServerPlayer player, Run run) {
            this.h = h;
            this.player = player;
            this.run = run;
        }

        void tick() {
            if (!run.areaReady()) return;
            if (run.phase() == Run.Phase.CLEARED) {
                if (run.lootOffer() != null) run.chooseLoot(player, run.stats().rooms, false);
                if (run.offerDebug(player).contains("orb=none")) takeExit();
                else chooseBoon();
                return;
            }
            if (run.waves().encounterActive() && run.waves().hasCurrentWaveEnemies()) {
                fight();
            } else if (run.waves().wave() < 0) {
                chooseBoon();
            }
        }

        private void chooseBoon() {
            String offer = run.offerDebug(player);
            if (offer.contains("orb=none")) return;
            move(run.arenaCenter());
            if (!offer.contains("shown=true")) return;
            if (lastRevision != run.offerRevision()) {
                lastRevision = run.offerRevision();
                menuAt = h.getTick();
                Messages.BoonMenu.handle(new Messages.BoonMenu(lastRevision, true), player);
            } else if (h.getTick() - menuAt >= 3) {
                Messages.BoonMenu.handle(new Messages.BoonMenu(lastRevision, false), player);
                run.boonAction(player, 2, lastRevision);
            }
        }

        private void fight() {
            var enemies = run.waves().aliveEntities();
            if (enemies.isEmpty()) return;
            if (room != run.stats().rooms || wave != run.waves().wave()) {
                if (run.stats().rooms == 1 && run.waves().wave() == 0 && player.tickCount < 65) return;
                if (room != run.stats().rooms) {
                    room = run.stats().rooms;
                    plannedWaves.add(run.waves().waveCount());
                    used.clear();
                }
                int nextWave = run.waves().wave();
                if (room == 1 && nextWave == 0) {
                    var center = run.center();
                    move(ArenaBuilder.standPos(center, 5, 7));
                    signalTarget = (Mob) enemies.getFirst();
                    signalTarget.setNoAi(true);
                    signalTarget.setHealth(1);
                    signalTarget.teleportTo(center.getX() + 5.5, player.getY(), center.getZ() + 0.5);
                    var control = center.offset(5, 1, 5);
                    run.hazards().onSweep(player, new AABB(control), true);
                    used.add(control);
                    h.assertFalse(run.level().getBlockState(control).getValue(com.razlom.block.ArenaControlBlock.LIT),
                            "якорь запущен броском");
                    player.getAbilities().invulnerable = false;
                    h.assertTrue(Damage.enemyHitsPlayer(signalTarget, player, 2), "входящий урон");
                    player.getAbilities().invulnerable = true;
                    player.setDeltaMovement(Vec3.ZERO);
                } else {
                    if (!useEnvironment(nextWave)) return;
                    Vec3 point = enemies.getFirst().position();
                    move(point.add(0, 0, 2));
                }
                wave = nextWave;
                attackAt = h.getTick() + 27;
                return;
            }
            if (h.getTick() < attackAt) return;
            if (signalTarget != null) {
                h.assertTrue(!signalTarget.isAlive() && run.stats().gold >= 1, "импульс убил цель и принёс золото");
                signalTarget = null;
            }
            for (var entity : enemies) if (entity instanceof LivingEntity enemy) {
                Damage.playerHits(player, enemy, 10000, Damage.Kind.STRIKE, player.position(), false, true, 0, 0);
            }
        }

        private boolean useEnvironment(int nextWave) {
            // Контрольные блоки предпочитаем одноразовым урнам: мышь имитируется на серверной границе.
            for (String kind : List.of("bell", "conduit", "casting_mold", "valve", "urn", "pillar")) {
                for (var hazard : run.layout().extra().hazards()) {
                    if (!kind.equals(hazard.type())) continue;
                    BlockPos pos = run.center().offset(hazard.pos()[0], 1, hazard.pos()[1]);
                    if (used.contains(pos) && h.getTick() < attackAt + 300) continue;
                    Vec3 origin = Vec3.atBottomCenterOf(pos.south());
                    move(origin);
                    if ("conduit".equals(kind) || "casting_mold".equals(kind)) run.hazards().onSweep(player, new AABB(pos), true);
                    else run.hazards().onStrike(player, new AttackShape.Circle(origin.x, origin.y, origin.z, 2f));
                    var waveUses = run.telemetry().report().rooms().getLast().playerUsesByWave();
                    if (waveUses.getOrDefault(nextWave + 1, java.util.Map.of()).containsKey(kind)) {
                        used.add(pos);
                        return true;
                    }
                }
            }
            return false;
        }

        private void takeExit() {
            int index = switch (run.stats().rooms) {
                case 2, 3 -> 1;
                default -> 0;
            };
            int[] offset = run.exits().get(index);
            BlockPos pos = run.center().offset(offset[0], 1, offset[1]);
            run.level().getBlockState(pos).entityInside(run.level(), pos, player);
        }

        private void move(Vec3 point) {
            player.teleportTo(point.x, point.y, point.z);
            player.setDeltaMovement(Vec3.ZERO);
        }
    }
}
