package com.razlom.run;

import com.razlom.Razlom;
import com.razlom.combat.AttackShape;
import com.razlom.combat.CombatState;
import com.razlom.combat.Damage;
import com.razlom.registry.ModRegistry;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(Razlom.MODID)
@PrefixGameTestTemplate(false)
public final class PressCryptTests {
    @GameTest(template = "empty", batch = "press_crypt_success", timeoutTicks = 1600)
    public static void survivalTrialOffersLegendaryOrTwoBoons(GameTestHelper h) {
        var player = h.makeMockServerPlayerInLevel();
        player.setGameMode(GameType.SURVIVAL);
        var layout = RoomLayout.Loader.get(PressCrypt.ID);
        h.assertTrue(layout != null && layout.size() == 25 && !layout.extra().start(), "Склеп загружен как отдельное испытание");
        var run = RunManager.startRunUnchecked(player, layout);
        player.getAbilities().invulnerable = true;
        var center = run.center();
        h.assertTrue(run.hazards().laneCount() == 15
                && run.level().getBlockState(center.offset(0, 1, 9)).is(Blocks.LIGHT_WEIGHTED_PRESSURE_PLATE)
                && run.level().getBlockState(center.offset(0, 4, 7)).is(Blocks.PISTON), "15 прессов и педали на месте");
        var mask = PressCrypt.mask(center);
        h.assertTrue(run.level().getBlockState(mask).is(ModRegistry.DECOR_ANCHOR.get())
                && "press_mask_cracked".equals(com.razlom.block.DecorAnchorBlock.model(run.level().getBlockState(mask)).id)
                && "press_mask".equals(com.razlom.block.DecorAnchorBlock.model(run.level().getBlockState(mask.above(2))).id),
                "треснувшая маска отличается от верхнего ряда");
        run.waves().startEncounter();
        var firstFight = new long[1];
        var firstOfferRevision = new int[1];
        h.startSequence().thenWaitUntil(() -> {
                    var passage = center.offset(2, 1, 4);
                    h.assertTrue(run.level().getBrightness(net.minecraft.world.level.LightLayer.SKY, passage) < 10
                            && run.level().getBrightness(net.minecraft.world.level.LightLayer.BLOCK, passage) >= 8,
                            "проход освещён при закрытом своде");
                }).thenWaitUntil(() -> h.assertTrue(run.waves().fighting()
                        && run.waves().aliveEntities().stream().anyMatch(e -> e.getType() == ModRegistry.NICHE_KEEPER.get()),
                        "из первой группы вышел Хранитель ниш"))
                .thenExecute(() -> {
                    firstFight[0] = run.level().getGameTime();
                    run.waves().aliveEntities().forEach(Entity::discard);
                })
                .thenWaitUntil(() -> h.assertTrue(run.waves().aliveEntities().stream()
                        .anyMatch(e -> e.getType() == ModRegistry.COAL_IMP.get()), "в Склеп снова пришёл бес"))
                .thenExecute(() -> h.assertTrue(run.phase() == Run.Phase.ARENA && run.lootOffer() == null,
                        "пустая первая группа не завершила испытание"))
                .thenWaitUntil(() -> h.assertTrue(run.phase() == Run.Phase.CLEARED, "прошли 45 секунд"))
                .thenExecute(() -> {
                    h.assertTrue(run.level().getGameTime() - firstFight[0] >= PressCrypt.DURATION - 85
                            && run.lootOffer() != null && run.lootOffer().legend() != null
                            && run.waves().aliveEntities().isEmpty(), "таймер закончился, выдан выбор легендарной награды");
                    run.chooseLoot(player, run.stats().rooms, false);
                    player.teleportTo(run.level(), run.arenaCenter().x, run.arenaCenter().y, run.arenaCenter().z, 0, 0);
                })
                .thenWaitUntil(() -> h.assertTrue(run.offerDebug(player).contains("shown=true"), "показан первый дар"))
                .thenExecute(() -> {
                    firstOfferRevision[0] = run.offerRevision();
                    run.pickBoon(player, 0);
                    h.assertTrue(run.promptLoot(player), "выход ждёт второго дара");
                })
                .thenWaitUntil(() -> h.assertTrue(run.offerDebug(player).contains("shown=true")
                        && run.offerRevision() > firstOfferRevision[0], "показан второй независимый выбор"))
                .thenExecute(() -> {
                    run.pickBoon(player, 0);
                    h.assertTrue(!run.promptLoot(player) && run.loadout().all().stream().mapToInt(b -> b.level()).sum() >= 1,
                            "после двух выборов выход доступен");
                    RunManager.endRun(run, RunManager.EndReason.DEATH);
                }).thenSucceed();
    }

    @GameTest(template = "empty", batch = "press_crypt_pedal", timeoutTicks = 800)
    public static void dashTriggersPedalAndDamageContinuesNormalWave(GameTestHelper h) {
        var player = h.makeMockServerPlayerInLevel();
        player.setGameMode(GameType.SURVIVAL);
        var run = RunManager.startRunUnchecked(player, RoomLayout.Loader.get(PressCrypt.ID));
        var center = run.center();
        var victim = ModRegistry.COAL_IMP.get().create(run.level());
        run.waves().startEncounter();
        h.startSequence().thenWaitUntil(() -> h.assertTrue(run.waves().encounterActive(), "волна началась"))
                .thenExecute(() -> {
                    run.waves().aliveEntities().forEach(e -> ((Mob) e).setNoAi(true));
                    victim.core().runId = run.id();
                    victim.setNoAi(true);
                    victim.setPos(ArenaBuilder.standPos(center, 0, 7));
                    run.level().addFreshEntity(victim);
                    move(player, run, -2, 9);
                    run.combat().requestDash(player, 1, 0);
                    move(player, run, 2, 9);
                })
                .thenExecuteAfter(CombatState.dashTicks() + 5, () -> h.assertTrue(victim.isAlive()
                        && run.hazards().warningAt(victim.getBoundingBox()) != null, "педаль запустила предупреждение"))
                .thenWaitUntil(() -> h.assertTrue(!victim.isAlive(), "рывок запустил внеочередной удар под бесом"))
                .thenWaitUntil(() -> h.assertTrue(run.waves().fighting() && player.tickCount >= 65, "волна загружена"))
                .thenExecute(() -> {
                    var mask = Vec3.atCenterOf(PressCrypt.mask(center));
                    int gold = run.stats().gold;
                    var crack = new AttackShape.Circle(mask.x, mask.y - 1, mask.z, 1);
                    run.hazards().onStrike(player, crack);
                    run.hazards().onStrike(player, crack);
                    h.assertTrue(run.stats().gold == gold + 30
                            && run.level().getBlockState(PressCrypt.mask(center)).is(Blocks.SHROOMLIGHT),
                            "секретная маска исчезла и выдала золото один раз");
                    move(player, run, 2, 10);
                    player.setHealth(player.getMaxHealth());
                    player.invulnerableTime = 0;
                    float health = player.getHealth();
                    player.hurt(Damage.source(run.level(), ModRegistry.DMG_STRIKE, null), 2);
                    h.assertTrue(player.getHealth() < health && !run.pressCrypt().keepsWaveOpen()
                            && run.phase() == Run.Phase.ARENA, "полученный урон завершает бонусное испытание");
                    run.waves().aliveEntities().forEach(Entity::discard);
                })
                .thenWaitUntil(() -> h.assertTrue(run.phase() == Run.Phase.CLEARED && run.lootOffer() == null,
                        "зачистка обычной волны открыла выходы без легендарной награды"))
                .thenExecute(() -> RunManager.endRun(run, RunManager.EndReason.DEATH))
                .thenSucceed();
    }

    private static void move(net.minecraft.server.level.ServerPlayer player, Run run, int x, int z) {
        Vec3 pos = ArenaBuilder.standPos(run.center(), x, z);
        player.teleportTo(run.level(), pos.x, pos.y, pos.z, 0, 0);
        player.setDeltaMovement(Vec3.ZERO);
    }
}
