package com.razlom.run;

import com.razlom.RazlomConfig;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomModelData;
import net.minecraft.world.item.component.ItemLore;

import javax.annotation.Nullable;

import java.util.List;
import java.util.Locale;

/** Оружие забега. Сервер использует те же параметры, которые передаёт в окно сравнения. */
public record WeaponLoot(WeaponId weapon, Tier tier, Affix affix) {
    public enum Tier {
        COMMON(0xFFFFFF, 10, 1), RARE(0x55AAFF, 18, 2), EPIC(0xC060FF, 26, 3), LEGENDARY(0xFFAA35, 0, 0);

        private final int color, percent, ticks;

        Tier(int color, int percent, int ticks) {
            this.color = color;
            this.percent = percent;
            this.ticks = ticks;
        }

        public int color() { return color; }
        public String key() { return "razlom.loot.tier." + name().toLowerCase(Locale.ROOT); }
    }

    public enum Affix { NONE, POWER, TEMPO, REACH }

    public WeaponLoot {
        if (tier == Tier.LEGENDARY && (weapon != LegendaryWeapon.forClass(weapon.type()).weapon() || affix != Affix.NONE)) {
            throw new IllegalArgumentException("Легендарное оружие имеет фиксированный вариант и эффект");
        }
    }

    public record Stats(float hit, float finisher, float reach, float finisherReach, float angle, int interval) {
        public void write(FriendlyByteBuf buf) {
            buf.writeFloat(hit);
            buf.writeFloat(finisher);
            buf.writeFloat(reach);
            buf.writeFloat(finisherReach);
            buf.writeFloat(angle);
            buf.writeVarInt(interval);
        }

        public static Stats read(FriendlyByteBuf buf) {
            return new Stats(buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readVarInt());
        }
    }

    public record View(WeaponLoot gear, Stats stats) {
        public void write(FriendlyByteBuf buf) {
            buf.writeEnum(gear.weapon);
            buf.writeEnum(gear.tier);
            buf.writeEnum(gear.affix);
            stats.write(buf);
        }

        public static View read(FriendlyByteBuf buf) {
            var gear = new WeaponLoot(buf.readEnum(WeaponId.class), buf.readEnum(Tier.class), buf.readEnum(Affix.class));
            return new View(gear, Stats.read(buf));
        }
    }

    public static WeaponLoot starter(WeaponId weapon) {
        return new WeaponLoot(weapon, Tier.COMMON, Affix.NONE);
    }

    public static WeaponLoot roll(RiftClass type, boolean boosted, RandomSource random) {
        int rarity = random.nextInt(100);
        if (rarity >= (boosted ? 90 : 96)) return legendary(LegendaryWeapon.forClass(type));
        var weapons = WeaponId.forClass(type);
        Tier tier = rarity >= (boosted ? 80 : 90) ? Tier.EPIC : (boosted || rarity >= 65 ? Tier.RARE : Tier.COMMON);
        Affix[] affixes = Affix.values();
        return new WeaponLoot(weapons.get(random.nextInt(weapons.size())), tier,
                affixes[1 + random.nextInt(affixes.length - 1)]);
    }

    public static WeaponLoot legendary(LegendaryWeapon legend) {
        return new WeaponLoot(legend.weapon(), Tier.LEGENDARY, Affix.NONE);
    }

    public @Nullable LegendaryWeapon legend() {
        return tier == Tier.LEGENDARY ? LegendaryWeapon.forClass(weapon.type()) : null;
    }

    public Component title() {
        var legend = legend();
        return legend == null ? Component.translatable(weapon.titleKey()) : legend.title();
    }

    public Component affixDescription() {
        var legend = legend();
        if (legend != null) return legend.description();
        String key = "razlom.loot.affix." + affix.name().toLowerCase(Locale.ROOT);
        return switch (affix) {
            case NONE -> Component.translatable(key);
            case TEMPO -> Component.translatable(key, tier.ticks);
            default -> Component.translatable(key, tier.percent);
        };
    }

    public ItemStack stack() {
        var stack = new ItemStack(weapon.item());
        if (legend() != null) {
            stack.set(DataComponents.CUSTOM_MODEL_DATA, new CustomModelData(LegendaryWeapon.MODEL_DATA));
        }
        boolean enhanced = affix != Affix.NONE || legend() != null;
        if (enhanced || weapon == WeaponId.SHORT_BOW || weapon == WeaponId.LONG_BOW) {
            stack.set(DataComponents.CUSTOM_NAME, title().copy().withColor(tier.color));
        }
        if (enhanced) {
            stack.set(DataComponents.LORE, new ItemLore(List.of(affixDescription())));
        }
        return stack;
    }

    public View view() {
        return new View(this, stats());
    }

    public Stats stats() {
        float bonus = 1 + tier.percent / 100f;
        float power = affix == Affix.POWER ? bonus : 1;
        float reach = affix == Affix.REACH ? bonus : 1;
        Stats base = baseStats();
        return new Stats(base.hit * power, base.finisher * power, base.reach * reach, base.finisherReach * reach,
                base.angle, Math.max(1, base.interval - (affix == Affix.TEMPO ? tier.ticks : 0)));
    }

    private Stats baseStats() {
        int interval = RazlomConfig.ticks(RazlomConfig.HAMMER_MIN_INTERVAL);
        return switch (weapon.type()) {
            case HAMMER -> {
                float scale = weapon.hammer().strikeScale();
                yield new Stats(RazlomConfig.f(RazlomConfig.HAMMER_DAMAGE) * scale,
                        RazlomConfig.f(RazlomConfig.HAMMER_WAVE_DAMAGE) * scale,
                        RazlomConfig.f(RazlomConfig.HAMMER_RANGE) * scale,
                        RazlomConfig.f(RazlomConfig.HAMMER_WAVE_RADIUS) * scale,
                        RazlomConfig.f(RazlomConfig.HAMMER_ARC) * scale, Math.max(1, Math.round(interval * scale)));
            }
            case SWORD -> {
                var sword = weapon.sword();
                yield new Stats(sword.damage(false), sword.damage(true), sword.reach(), sword.reach(),
                        sword.arc(), interval + sword.extraTicks());
            }
            case ARCHER -> {
                var bow = weapon.bow();
                yield new Stats(bow.damage(false), bow.damage(true), bow.reach(), bow.reach(), 0, bow.interval());
            }
            case MAGE -> {
                var staff = weapon.staff();
                yield new Stats(staff.damage(false), staff.damage(true), staff.radius(false), staff.radius(true), 0, interval);
            }
        };
    }
}
