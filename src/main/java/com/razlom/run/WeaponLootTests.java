package com.razlom.run;

import com.google.gson.JsonParser;
import com.razlom.Razlom;
import com.razlom.boon.BoonDef;
import com.razlom.boon.BoonEvent;
import com.razlom.boon.BoonEvents;
import com.razlom.boon.BoonRarity;
import com.razlom.net.Messages;
import io.netty.buffer.Unpooled;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.EnumSet;
import java.util.List;

@GameTestHolder(Razlom.MODID)
@PrefixGameTestTemplate(false)
public final class WeaponLootTests {
    @GameTest(template = "empty", timeoutTicks = 800, batch = "weapon_loot")
    public static void rewardUsesDoorAndKeepsGearInsideRun(GameTestHelper h) {
        var player = h.makeMockServerPlayerInLevel();
        player.setGameMode(GameType.SURVIVAL);
        player.getInventory().setItem(0, Items.DIAMOND.getDefaultInstance());
        var layout = RoomLayout.parse("test:item_door", JsonParser.parseString("""
                {"size":21,"entry":[0,8],"spawns":[[0,-6]],"doors":[[0,-10]],
                 "routes":[{"door":0,"room":"razlom:foundry","reward":"item"}],
                 "encounter":[{"pattern":"plain","enemies":{"imp":1}}]}
                """).getAsJsonObject());
        var run = RunManager.startRunUnchecked(player, layout);
        h.assertTrue(run.doorRewards().equals(List.of(Run.Reward.ITEM)), "дверь показывает награду Предмет");
        run.onWaveCleared(0, true);
        RunManager.advance(run, 0);
        h.assertTrue(run.pendingReward() == Run.Reward.ITEM && run.lootOffer() == null, "до зачистки предмета нет");
        h.startSequence().thenWaitUntil(() -> h.assertTrue(run.areaReady(), "комната награды загружена"))
                .thenExecute(() -> {
                    run.onWaveCleared(0, true);
                    var dropped = run.lootOffer();
                    h.assertTrue(dropped != null && dropped.weapon().type() == run.combatClass()
                            && (dropped.affix() != WeaponLoot.Affix.NONE || dropped.legend() != null) && run.pendingReward() == null, "предмет выдан за зачистку");
                    h.assertTrue(run.offerDebug(player).contains("orb=none"), "дверь дала предмет");
                    int room = run.stats().rooms;
                    RunManager.advance(run, 0);
                    h.assertTrue(run.stats().rooms == room && run.lootOffer() == dropped, "выход сохраняет предмет, пока игрок выбирает");
                    Messages.ChooseLoot.handle(new Messages.ChooseLoot(run.id(), room - 1, true), player);
                    h.assertTrue(run.lootOffer() == dropped, "устаревший запрос не забирает находку");
                    Messages.ChooseLoot.handle(new Messages.ChooseLoot(run.id(), room, true), player);
                    Messages.ChooseLoot.handle(new Messages.ChooseLoot(run.id(), room, false), player);
                    h.assertTrue(run.lootOffer() == null && run.equipment().equals(dropped)
                            && player.getMainHandItem().is(dropped.weapon().item())
                            && run.combat().runTuning().minInterval() == dropped.stats().interval(),
                            "предмет экипирован один раз и его интервал используется в бою");

                    var center = run.arenaCenter();
                    var target = com.razlom.registry.ModRegistry.COAL_IMP.get().create(run.level());
                    target.core().runId = run.id();
                    target.setNoAi(true);
                    target.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH).setBaseValue(120);
                    target.setHealth(120);
                    target.moveTo(center.x, center.y, center.z + 1.8, 0, 0);
                    run.level().addFreshEntity(target);
                    player.teleportTo(run.level(), center.x, center.y, center.z, 0, 0);
                    float hp = target.getHealth();
                    run.combat().requestAttack(player);
                    float dealt = hp - target.getHealth();
                    h.assertTrue(Math.abs(dealt - dropped.stats().hit()) < .001,
                            "урон находки соответствует окну сравнения: " + dealt + " / " + dropped.stats().hit());

                    var wrongWeapon = dropped.weapon() == WeaponId.RIFT_HAMMER ? WeaponId.LIGHT_HAMMER : WeaponId.RIFT_HAMMER;
                    var wrong = BoonDef.parse("test:dormant", JsonParser.parseString("""
                            {"school":"soul","slot":"passive","weapon":"%s",
                             "rules":[{"event":"hit","effects":[{"type":"heal","amount":2}]}]}
                            """.formatted(wrongWeapon.name())).getAsJsonObject());
                    run.loadout().add(wrong, BoonRarity.COMMON);
                    player.setHealth(10);
                    BoonEvents.fire(player, BoonEvent.HIT, null, player.position());
                    h.assertTrue(player.getHealth() == 10 && run.loadout().has(wrong.id()), "дар старого оружия остался в наборе и не действует");
                    RunManager.endRun(run, RunManager.EndReason.DEATH);
                    h.assertTrue(player.getInventory().getItem(0).is(Items.DIAMOND), "после забега вернулся исходный инвентарь");
                }).thenSucceed();
    }

    @GameTest(template = "empty", batch = "weapon_loot")
    public static void rarityAndAffixesMatchTheComparison(GameTestHelper h) {
        var weapon = WeaponId.SHORT_BOW;
        var base = WeaponLoot.starter(weapon);
        var power = new WeaponLoot(weapon, WeaponLoot.Tier.RARE, WeaponLoot.Affix.POWER);
        var tempo = new WeaponLoot(weapon, WeaponLoot.Tier.EPIC, WeaponLoot.Affix.TEMPO);
        var reach = new WeaponLoot(weapon, WeaponLoot.Tier.COMMON, WeaponLoot.Affix.REACH);
        h.assertTrue(Math.abs(power.stats().hit() - base.stats().hit() * 1.18) < .001
                && tempo.stats().interval() == base.stats().interval() - 3
                && Math.abs(reach.stats().reach() - base.stats().reach() * 1.1) < .001,
                "урон, темп и дальность рассчитаны с учётом редкости");
        var tiers = EnumSet.noneOf(WeaponLoot.Tier.class);
        var random = RandomSource.create(43);
        for (int i = 0; i < 250; i++) {
            var found = WeaponLoot.roll(RiftClass.ARCHER, false, random);
            tiers.add(found.tier());
            h.assertTrue(found.weapon().type() == RiftClass.ARCHER
                    && (found.affix() != WeaponLoot.Affix.NONE || found.legend() == LegendaryWeapon.UMBRA_NEEDLE),
                    "лут подходит классу и имеет аффикс");
            h.assertTrue(WeaponLoot.roll(RiftClass.ARCHER, true, random).tier() != WeaponLoot.Tier.COMMON,
                    "усиленная дверь даёт редкое или эпическое оружие");
        }
        h.assertTrue(tiers.equals(EnumSet.allOf(WeaponLoot.Tier.class)), "из обычных дверей выпадают четыре редкости");
        var offer = new Messages.LootOffer(42, 2, base.view(), power.view(), List.of("boon.razlom.storm_stride"));
        var buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            Messages.LootOffer.CODEC.encode(buffer, offer);
            h.assertTrue(Messages.LootOffer.CODEC.decode(buffer).equals(offer), "параметры и предупреждение дошли до клиента");
        } finally {
            buffer.release();
        }
        h.succeed();
    }
}
