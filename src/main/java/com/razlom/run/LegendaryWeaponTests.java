package com.razlom.run;

import com.google.gson.JsonParser;
import com.razlom.Razlom;
import com.razlom.entity.CoalImp;
import com.razlom.entity.ThrownHammer;
import com.razlom.net.Messages;
import com.razlom.registry.ModRegistry;
import io.netty.buffer.Unpooled;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.Locale;

@GameTestHolder(Razlom.MODID)
@PrefixGameTestTemplate(false)
public final class LegendaryWeaponTests {
    @GameTest(template = "empty", batch = "legendary_loot")
    public static void eachClassRollsItsOwnLegendaryWeapon(GameTestHelper h) {
        for (var type : RiftClass.values()) {
            var expected = LegendaryWeapon.forClass(type);
            var random = RandomSource.create(52);
            int normal = 0, boosted = 0;
            for (int i = 0; i < 500; i++) {
                var commonDoor = WeaponLoot.roll(type, false, random);
                var hardDoor = WeaponLoot.roll(type, true, random);
                if (commonDoor.legend() != null) {
                    h.assertTrue(commonDoor.legend() == expected, "легенда для своего класса");
                    normal++;
                }
                if (hardDoor.legend() != null) {
                    h.assertTrue(hardDoor.legend() == expected, "усиленная дверь сохраняет класс легенды");
                    boosted++;
                }
            }
            h.assertTrue(normal > 0 && boosted > normal, "усиленная дверь чаще даёт легенду");
            var loot = WeaponLoot.legendary(expected);
            var stack = loot.stack();
            h.assertTrue(stack.get(DataComponents.CUSTOM_MODEL_DATA).value() == LegendaryWeapon.MODEL_DATA
                    && stack.get(DataComponents.LORE).lines().contains(loot.affixDescription()),
                    "предмет получил модель и описание легендарного эффекта");
            var buffer = new FriendlyByteBuf(Unpooled.buffer());
            try {
                loot.view().write(buffer);
                h.assertTrue(WeaponLoot.View.read(buffer).equals(loot.view()), "легенда передаётся в сравнение");
            } finally {
                buffer.release();
            }
        }
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 360, batch = "legendary_hammer")
    public static void thunderAnvilStrikesLightningAfterFinisher(GameTestHelper h) {
        var run = equipped(h, LegendaryWeapon.THUNDER_ANVIL);
        var target = new CoalImp[1];
        int interval = run.equipment().stats().interval();
        h.startSequence().thenWaitUntil(() -> h.assertTrue(roomReady(run), "арена готова"))
                .thenExecute(() -> {
                    target[0] = spawn(run, -2);
                    position(run, 0, 0);
                    attack(run, target[0], -2);
                })
                .thenExecuteAfter(interval, () -> attack(run, target[0], -2))
                .thenExecuteAfter(interval, () -> {
                    float before = target[0].getHealth();
                    attack(run, target[0], -2);
                    h.assertTrue(close(before - target[0].getHealth(), run.equipment().stats().finisher() + 4),
                            "финишер нанёс урон удара и молнии");
                    run.combat().requestSpecial(run.player(), 180);
                    h.assertTrue(run.level().getEntitiesOfClass(ThrownHammer.class, run.arenaInner(),
                            ThrownHammer::isLegendaryHammer).size() == 1, "брошен легендарный молот");
                    finish(run);
                }).thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 360, batch = "legendary_sword")
    public static void watchbladeEmpowersOnlyTheNextLandedSwing(GameTestHelper h) {
        var run = equipped(h, LegendaryWeapon.WATCHBLADE);
        var target = new CoalImp[1];
        float damage = run.equipment().stats().hit();
        h.startSequence().thenWaitUntil(() -> h.assertTrue(roomReady(run), "арена готова"))
                .thenExecute(() -> {
                    target[0] = spawn(run, 2);
                    var center = run.arenaCenter();
                    run.player().teleportTo(run.level(), center.x, center.y, center.z, 0, 0);
                    var player = run.player();
                    run.combat().requestSpecial(player, 0);
                    h.assertTrue(run.combat().classAbilities().guarded(player, target[0].position(), target[0], 8) == 2,
                            "щит успешно заблокировал");
                    float before = target[0].getHealth();
                    attack(run, target[0], 2);
                    h.assertTrue(close(before - target[0].getHealth(), damage * 1.35f), "ответный удар усилен");
                })
                .thenExecuteAfter(run.equipment().stats().interval(), () -> {
                    float before = target[0].getHealth();
                    attack(run, target[0], 2);
                    h.assertTrue(close(before - target[0].getHealth(), damage), "усиление израсходовано первым попаданием");
                    finish(run);
                }).thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 360, batch = "legendary_bow")
    public static void umbraNeedleHitsASecondTargetForHalfDamage(GameTestHelper h) {
        var run = equipped(h, LegendaryWeapon.UMBRA_NEEDLE);
        h.startSequence().thenWaitUntil(() -> h.assertTrue(roomReady(run), "арена готова"))
                .thenExecute(() -> {
                    var first = spawn(run, -6);
                    var second = spawn(run, -9);
                    position(run, 0, 7);
                    run.combat().requestAttack(run.player());
                    float damage = run.equipment().stats().hit();
                    h.assertTrue(close(100 - first.getHealth(), damage) && close(100 - second.getHealth(), damage / 2),
                            "первая цель получила полный урон, вторая — половину");
                    finish(run);
                }).thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 360, batch = "legendary_staff")
    public static void voidSpindleOpensVortexOnFinisher(GameTestHelper h) {
        var run = equipped(h, LegendaryWeapon.VOID_SPINDLE);
        RunManager.advance(run, 0);
        h.assertTrue(run.phase() == Run.Phase.ARENA && run.equipment().legend() == LegendaryWeapon.VOID_SPINDLE,
                "веретено перешло в следующую комнату");
        var target = new CoalImp[1];
        int interval = run.equipment().stats().interval();
        var stats = run.equipment().stats();
        var probe = new CoalImp[1];
        h.startSequence().thenWaitUntil(() -> h.assertTrue(roomReady(run), "арена готова"))
                .thenExecute(() -> {
                    target[0] = spawn(run, -6);
                    position(run, 0, 9);
                    attack(run, target[0], -6);
                    h.assertTrue(close(100 - target[0].getHealth(), stats.hit()), "первый удар попал");
                })
                .thenExecuteAfter(interval, () -> {
                    position(run, 0, 9);
                    attack(run, target[0], -6);
                })
                .thenExecuteAfter(interval, () -> {
                    position(run, 0, 9);
                    float before = target[0].getHealth();
                    attack(run, target[0], -6);
                    float dealt = before - target[0].getHealth();
                    h.assertTrue(close(dealt, stats.finisher()), "финишер попал: " + dealt);
                    target[0].discard();
                    probe[0] = spawn(run, -6);
                })
                .thenWaitUntil(() -> h.assertTrue(probe[0].getHealth() < 99.9f,
                        "воронка задела новую цель в точке финишера"))
                .thenExecute(() -> finish(run)).thenSucceed();
    }

    private static Run equipped(GameTestHelper h, LegendaryWeapon legendary) {
        var player = h.makeMockServerPlayerInLevel();
        player.setGameMode(GameType.SURVIVAL);
        var type = legendary.weapon().type();
        player.getPersistentData().putString("RazlomClass", type.name());
        var fixture = RoomLayout.parse("test:" + legendary.name().toLowerCase(Locale.ROOT), JsonParser.parseString("""
                {"size":25,"entry":[0,9],"spawns":[[0,-6]],"doors":[[0,-12]],"next":["razlom:foundry_yard"],
                 "encounter":[{"pattern":"plain","enemies":{"imp":1}}]}
                """).getAsJsonObject());
        var run = RunManager.startRun(player, fixture, true);
        run.chooseBranch(player, 0);
        run.onWaveCleared(0, true);
        run.offerWeaponLoot(player, WeaponLoot.legendary(legendary));
        Messages.ChooseLoot.handle(new Messages.ChooseLoot(run.id(), run.stats().rooms, true), player);
        h.assertTrue(run.equipment().legend() == legendary && run.lootOffer() == null,
                "легендарный предмет экипирован через награду");
        return run;
    }

    private static boolean roomReady(Run run) {
        return run.areaReady() && run.level().isPositionEntityTicking(run.center().offset(0, 1, -9));
    }

    private static CoalImp spawn(Run run, double z) {
        var target = ModRegistry.COAL_IMP.get().create(run.level());
        target.core().runId = run.id();
        target.setNoAi(true);
        target.getAttribute(Attributes.MAX_HEALTH).setBaseValue(100);
        target.setHealth(100);
        moveTarget(run, target, z);
        run.level().addFreshEntity(target);
        return target;
    }

    private static void moveTarget(Run run, CoalImp target, double z) {
        var center = run.arenaCenter();
        target.moveTo(center.x, center.y, center.z + z, 0, 0);
        target.setDeltaMovement(Vec3.ZERO);
    }

    private static void attack(Run run, CoalImp target, double z) {
        moveTarget(run, target, z);
        run.combat().requestAttack(run.player());
    }

    private static void position(Run run, double z, float pitch) {
        var center = run.arenaCenter();
        run.player().teleportTo(run.level(), center.x, center.y, center.z + z, 180, pitch);
    }

    private static boolean close(float actual, float expected) {
        return Math.abs(actual - expected) < .001;
    }

    private static void finish(Run run) {
        RunManager.endRun(run, RunManager.EndReason.DEATH);
    }
}
