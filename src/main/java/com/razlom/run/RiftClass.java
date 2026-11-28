package com.razlom.run;

import com.razlom.boon.BoonDef.School;
import com.razlom.net.Messages;
import com.razlom.net.Net;
import com.razlom.registry.ModRegistry;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;

public enum RiftClass {
    HAMMER(0, Branch.MIXED, Branch.FLAME, Branch.STORM, Branch.FROST, Branch.SOUL, Branch.DECAY, Branch.VOID, Branch.SPACE),
    SWORD(65, Branch.LIGHT, Branch.DECAY),
    ARCHER(70, Branch.STORM, Branch.POISON, Branch.FROST),
    MAGE(90, Branch.SUMMON, Branch.FLAME, Branch.VOID, Branch.SPACE);

    public enum Branch {
        MIXED(School.FLAME, School.STORM, School.SOUL, School.FROST, School.DECAY, School.VOID, School.SPACE, School.DUO),
        FLAME(School.FLAME), STORM(School.STORM), FROST(School.FROST), LIGHT(School.LIGHT), DECAY(School.DECAY),
        POISON(School.POISON), SOUL(School.SOUL), SUMMON(School.SUMMON), VOID(School.VOID), SPACE(School.SPACE);

        private final Set<School> schools;

        Branch(School... schools) { this.schools = Set.of(schools); }
        public Set<School> schools() { return schools; }
        public Component title() { return Component.translatable("razlom.branch." + key()); }
        public Component description() { return Component.translatable("razlom.branch." + key() + ".desc"); }
        private String key() { return name().toLowerCase(java.util.Locale.ROOT); }
    }

    private static final int LONG_BOW_OPTION = values().length;
    private static final int BINDING_STAFF_OPTION = LONG_BOW_OPTION + 1;
    private static final int HEAVY_SWORD_OPTION = BINDING_STAFF_OPTION + 1;
    private static final int LIGHT_HAMMER_OPTION = HEAVY_SWORD_OPTION + 1;
    private static final String SELECTED = "RazlomClass";
    private final List<Branch> branches;
    private final int specialTicks;

    RiftClass(int specialTicks, Branch... branches) {
        this.branches = List.of(branches);
        this.specialTicks = specialTicks;
    }

    public int specialTicks() { return specialTicks; }

    public Component specialLabel() {
        return Component.translatable(this == HAMMER ? "razlom.hud.special" : "razlom.hud.special." + key());
    }

    public static RiftClass fromWeapon(net.minecraft.world.item.ItemStack stack) {
        if (stack.is(Items.IRON_SWORD) || stack.is(ModRegistry.HEAVY_SWORD.get())) return SWORD;
        if (stack.is(Items.BOW) || stack.is(ModRegistry.LONG_BOW.get())) return ARCHER;
        if (stack.is(Items.BLAZE_ROD) || stack.is(ModRegistry.SPELLBINDER_STAFF.get())
                || stack.is(ModRegistry.BINDING_STAFF.get())) return MAGE;
        return HAMMER;
    }
    public List<Branch> branches() { return branches; }
    public Component title() { return Component.translatable("razlom.class." + key()); }
    public Component description() { return Component.translatable("razlom.class." + key() + ".desc"); }
    private String key() { return name().toLowerCase(java.util.Locale.ROOT); }

    public static RiftClass selected(ServerPlayer player) {
        String saved = player.getPersistentData().getString(SELECTED);
        for (RiftClass type : values()) if (type.name().equals(saved)) return type;
        return HAMMER;
    }

    public static int rackOptionCount() { return LIGHT_HAMMER_OPTION + 1; }

    private static RiftClass rackClass(int index) {
        if (index == LONG_BOW_OPTION) return ARCHER;
        if (index == BINDING_STAFF_OPTION) return MAGE;
        if (index == HEAVY_SWORD_OPTION) return SWORD;
        if (index == LIGHT_HAMMER_OPTION) return HAMMER;
        return values()[index];
    }

    private static ArcherBow rackBow(int index) {
        return index == LONG_BOW_OPTION ? ArcherBow.LONG : ArcherBow.SHORT;
    }

    private static MageStaff rackStaff(int index) {
        return index == BINDING_STAFF_OPTION ? MageStaff.BINDING : MageStaff.SPELLBINDER;
    }

    private static SwordWeapon rackSword(int index) {
        return index == HEAVY_SWORD_OPTION ? SwordWeapon.HEAVY : SwordWeapon.STANDARD;
    }

    private static HammerWeapon rackHammer(int index) {
        return index == LIGHT_HAMMER_OPTION ? HammerWeapon.LIGHT : HammerWeapon.STANDARD;
    }

    public static Component rackTitle(int index) {
        RiftClass type = rackClass(index);
        return switch (type) {
            case ARCHER -> rackBow(index).title();
            case MAGE -> rackStaff(index).title();
            case SWORD -> rackSword(index).title();
            case HAMMER -> rackHammer(index).title();
        };
    }

    public static Component rackDescription(int index) {
        RiftClass type = rackClass(index);
        return switch (type) {
            case ARCHER -> rackBow(index).description();
            case MAGE -> rackStaff(index).description();
            case SWORD -> rackSword(index).description();
            case HAMMER -> rackHammer(index).description();
        };
    }

    static void copySelection(ServerPlayer original, ServerPlayer current) {
        if (original.getPersistentData().contains(SELECTED)) {
            current.getPersistentData().putString(SELECTED, selected(original).name());
            ArcherBow.selected(original).save(current);
            MageStaff.selected(original).save(current);
            SwordWeapon.selected(original).save(current);
            HammerWeapon.selected(original).save(current);
        }
    }

    public static void showRack(ServerPlayer player, BlockPos pos) {
        if (!canUseRack(player, pos)) return;
        RiftClass type = selected(player);
        int option = type.ordinal();
        if (type == ARCHER && ArcherBow.selected(player) == ArcherBow.LONG) option = LONG_BOW_OPTION;
        if (type == MAGE && MageStaff.selected(player) == MageStaff.BINDING) option = BINDING_STAFF_OPTION;
        if (type == SWORD && SwordWeapon.selected(player) == SwordWeapon.HEAVY) option = HEAVY_SWORD_OPTION;
        if (type == HAMMER && HammerWeapon.selected(player) == HammerWeapon.LIGHT) option = LIGHT_HAMMER_OPTION;
        Net.toPlayer(player, new Messages.ClassChoice(pos, 0, option));
    }

    public static void choose(ServerPlayer player, BlockPos pos, int index) {
        if (index < 0 || index >= rackOptionCount() || !canUseRack(player, pos)) return;
        RiftClass type = rackClass(index);
        if (type == ARCHER) rackBow(index).save(player);
        if (type == MAGE) rackStaff(index).save(player);
        if (type == SWORD) rackSword(index).save(player);
        if (type == HAMMER) rackHammer(index).save(player);
        player.getPersistentData().putString(SELECTED, type.name());
        player.displayClientMessage(Component.translatable("razlom.class.selected", rackTitle(index)), true);
    }

    private static boolean canUseRack(ServerPlayer player, BlockPos pos) {
        return RunManager.get(player) == null && HubManager.isRazlomWorld(player.server) && player.isAlive()
                && player.serverLevel() == player.server.overworld() && !player.isSpectator() && player.distanceToSqr(pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5) <= 36
                && player.level().getBlockState(pos).is(ModRegistry.WEAPON_RACK.get());
    }

    void equip(ServerPlayer player, Run run) {
        player.getInventory().setItem(0, run.equipment().stack());
        if (this == SWORD) player.setItemInHand(net.minecraft.world.InteractionHand.OFF_HAND,
                new net.minecraft.world.item.ItemStack(Items.SHIELD));
        player.inventoryMenu.broadcastChanges();
    }
}
