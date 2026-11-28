package com.razlom.run;

import com.razlom.Razlom;
import com.razlom.combat.Damage;
import com.razlom.entity.EliteAffixes;
import com.razlom.entity.EliteAffixes.Affix;
import com.razlom.entity.RiftMonster;
import java.util.HashSet;
import java.util.List;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(Razlom.MODID)
@PrefixGameTestTemplate(false)
public final class EliteAffixTests {
    @GameTest(template = "empty", batch = "affix_roll")
    public static void combinationsAreVaried(GameTestHelper h) {
        var rolls = new HashSet<Integer>();
        var allowed = new HashSet<Affix>();
        var random = RandomSource.create(36);
        for (int i = 0; i < 28; i++) {
            int mask = EliteAffixes.roll(random, 3);
            var affixes = EliteAffixes.fromMask(mask);
            rolls.add(mask);
            allowed.addAll(affixes);
            h.assertTrue(affixes.size() == 3, "три разных аффикса");
        }
        h.assertTrue(rolls.size() >= 10 && allowed.size() == 7, "встречаются разные комбинации и все семь аффиксов");
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 240, batch = "affix_combat")
    public static void affixesAffectCombat(GameTestHelper h) {
        var player = h.makeMockServerPlayerInLevel();
        player.setGameMode(GameType.SURVIVAL);
        Run run = RunManager.startRunUnchecked(player);
        player.getAbilities().invulnerable = true;
        var middle = run.arenaCenter();
        RiftMonster[] probe = new RiftMonster[1];
        float[] hp = new float[1];
        h.startSequence().thenWaitUntil(() -> h.assertTrue(run.areaReady() && player.tickCount >= 65, "комната готова"))
                .thenExecute(() -> run.waves().startNextWave(0))
                .thenWaitUntil(() -> h.assertTrue(run.waves().fighting(), "первая волна активна"))
                .thenExecute(() -> {
                    for (var enemy : run.waves().aliveEntities()) ((Mob) enemy).setNoAi(true);
                    var mob = (RiftMonster) run.waves().aliveEntities().getFirst();
                    probe[0] = mob;
                    mob.teleportTo(middle.x + 1, middle.y, middle.z);
                    int mask = 0;
                    for (Affix affix : List.of(Affix.CAST, Affix.MIRROR, Affix.RINGING, Affix.ERASING, Affix.POSTHUMOUS, Affix.FAST)) {
                        mask |= affix.bit();
                    }
                    float previousHp = mob.getMaxHealth();
                    var speed = mob.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED);
                    double baseSpeed = speed.getBaseValue();
                    EliteAffixes.equip(mob, mob.core(), mask);
                    h.assertTrue(mob.isCurrentlyGlowing() && mob.getTeamColor() == 0x41E0CD
                            && mob.isCustomNameVisible(), "аура и подпись");
                    h.assertTrue(Math.abs(mob.getMaxHealth() - previousHp * 2) < .01
                            && Math.abs(speed.getBaseValue() - 1.4 * baseSpeed) < .01, "элитное HP и быстрый аффикс");
                    player.teleportTo(middle.x, middle.y, middle.z);
                    player.getAbilities().invulnerable = false;
                    float before = player.getHealth();
                    h.assertTrue(hit(player, mob, Damage.Kind.SPECIAL, false, 8) == 0 && player.getHealth() < before,
                            "бросок отражён в игрока");
                    player.setDeltaMovement(Vec3.ZERO);
                    before = player.getHealth();
                    run.heal(player, 4);
                    h.assertTrue(player.getHealth() == before, "стирающая аура блокирует лечение");
                    player.teleportTo(middle.x - 4, middle.y, middle.z);
                    run.heal(player, 4);
                    h.assertTrue(player.getHealth() > before, "за пределами ауры лечение работает");
                    player.teleportTo(middle.x, middle.y, middle.z);
                    h.assertTrue(Math.abs(hit(player, mob, Damage.Kind.STRIKE, false, 6) - 1.8f) < .01, "литая броня снижает урон");
                    h.assertTrue(Math.abs(hit(player, mob, Damage.Kind.STRIKE, true, 6) - 6) < .01, "финишер снимает броню");
                    h.assertTrue(Math.abs(hit(player, mob, Damage.Kind.STRIKE, false, 6) - 6) < .01, "сломанная броня не восстанавливается");
                    h.assertFalse(run.combat().stunned(run.level().getGameTime()), "перед оглушением есть предупреждение");
                })
                .thenWaitUntil(() -> h.assertTrue(run.combat().stunned(run.level().getGameTime()), "звон оглушает вблизи"))
                .thenExecute(() -> {
                    run.combat().requestSpecial(player, 0);
                    h.assertFalse(run.combat().hammerFlying(), "оглушение блокирует бросок");
                })
                .thenWaitUntil(() -> h.assertFalse(run.combat().stunned(run.level().getGameTime()), "оглушение проходит"))
                .thenExecute(() -> {
                    player.setHealth(player.getMaxHealth());
                    player.teleportTo(middle.x, middle.y, middle.z);
                    hp[0] = player.getHealth();
                    hit(player, probe[0], Damage.Kind.ENVIRONMENT, false, 10000);
                })
                .thenExecuteAfter(16, () -> h.assertTrue(player.getHealth() == hp[0], "взрыв не мгновенный"))
                .thenWaitUntil(() -> h.assertTrue(player.getHealth() < hp[0], "посмертный взрыв попал"))
                .thenExecute(() -> {
                    probe[0] = (RiftMonster) run.waves().aliveEntities().getFirst();
                    EliteAffixes.equip(probe[0], probe[0].core(), Affix.SCORCHING.bit());
                    probe[0].teleportTo(middle.x + 4, middle.y, middle.z);
                    hp[0] = player.getHealth();
                })
                .thenExecuteAfter(12, () -> {
                    h.assertTrue(player.getHealth() == hp[0], "огненный след локален");
                    probe[0].teleportTo(middle.x + 8, middle.y, middle.z);
                    player.teleportTo(middle.x + 4, middle.y, middle.z);
                    player.setDeltaMovement(Vec3.ZERO);
                })
                .thenWaitUntil(() -> h.assertTrue(player.getHealth() < hp[0], "угли жгут после ухода элиты"))
                .thenExecute(() -> RunManager.endRun(run, RunManager.EndReason.DEATH)).thenSucceed();
    }

    private static float hit(net.minecraft.server.level.ServerPlayer player, RiftMonster mob,
                             Damage.Kind kind, boolean finisher, float amount) {
        return Damage.playerHits(player, mob, amount, kind, Vec3.ZERO, false, true, 0, 0, finisher);
    }
}
