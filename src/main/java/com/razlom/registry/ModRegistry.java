package com.razlom.registry;

import com.razlom.Razlom;
import com.razlom.block.HubStationBlock;
import com.razlom.block.RiftPortalBlock;
import com.razlom.entity.BoonOrb;
import com.razlom.entity.CoalImp;
import com.razlom.entity.Founder;
import com.razlom.entity.SlagDroplet;
import com.razlom.entity.FurnaceHound;
import com.razlom.entity.UrnBearer;
import com.razlom.entity.NicheKeeper;
import com.razlom.entity.SparkMage;
import com.razlom.entity.ThrownHammer;
import com.razlom.item.HammerItem;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModRegistry {
    public static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(Registries.BLOCK, Razlom.MODID);
    public static final DeferredRegister<Item> ITEMS = DeferredRegister.create(Registries.ITEM, Razlom.MODID);
    public static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(Registries.ENTITY_TYPE, Razlom.MODID);
    public static final DeferredRegister<net.minecraft.world.level.block.entity.BlockEntityType<?>> BLOCK_ENTITIES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, Razlom.MODID);
    public static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, Razlom.MODID);

    // --- blocks ---
    public static final DeferredHolder<Block, Block> RIFT_PORTAL = BLOCKS.register("rift_portal", () -> new RiftPortalBlock(
            BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_PURPLE).noCollission().strength(-1.0F, 3_600_000.0F)
                    .lightLevel(s -> 11).sound(SoundType.GLASS).pushReaction(PushReaction.BLOCK).noLootTable()));
    public static final DeferredHolder<Block, Block> WEAPON_RACK = BLOCKS.register("weapon_rack", () -> new HubStationBlock(HubStationBlock.Kind.WEAPON_RACK,
            BlockBehaviour.Properties.of().mapColor(MapColor.WOOD).strength(-1.0F, 3_600_000.0F).sound(SoundType.WOOD).noLootTable()));
    public static final DeferredHolder<Block, Block> FORGE_ALTAR = BLOCKS.register("forge_altar", () -> new HubStationBlock(HubStationBlock.Kind.FORGE,
            BlockBehaviour.Properties.of().mapColor(MapColor.STONE).strength(-1.0F, 3_600_000.0F).sound(SoundType.STONE)
                    .lightLevel(s -> 13).noLootTable()));

    public static final DeferredHolder<Block, Block> ARENA_CONTROL = BLOCKS.register("arena_control", () -> new com.razlom.block.ArenaControlBlock(
            BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(-1.0F, 3_600_000.0F).sound(SoundType.COPPER)
                    .lightLevel(state -> state.getValue(com.razlom.block.ArenaControlBlock.LIT) ? 11 : 0).noLootTable()));
    public static final DeferredHolder<Block, Block> DECOR_ANCHOR = BLOCKS.register("decor_anchor", () -> new com.razlom.block.DecorAnchorBlock(
            BlockBehaviour.Properties.of().mapColor(MapColor.NONE).noCollission().noOcclusion().strength(-1.0F, 3_600_000.0F).noLootTable()));
    @SuppressWarnings("DataFlowIssue")
    public static final DeferredHolder<net.minecraft.world.level.block.entity.BlockEntityType<?>, net.minecraft.world.level.block.entity.BlockEntityType<com.razlom.block.DecorBlockEntity>> DECOR_BE =
            BLOCK_ENTITIES.register("decor", () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder.of(com.razlom.block.DecorBlockEntity::new, DECOR_ANCHOR.get()).build(null));
    public static final DeferredHolder<Block, Block> MASK_ANCHOR = BLOCKS.register("mask_anchor", () -> new com.razlom.block.MaskAnchorBlock(
            BlockBehaviour.Properties.of().mapColor(MapColor.NONE).noCollission().noOcclusion().strength(-1.0F, 3_600_000.0F).noLootTable()));
    @SuppressWarnings("DataFlowIssue")
    public static final DeferredHolder<net.minecraft.world.level.block.entity.BlockEntityType<?>, net.minecraft.world.level.block.entity.BlockEntityType<com.razlom.block.MaskBlockEntity>> MASK_BE =
            BLOCK_ENTITIES.register("funeral_mask", () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder.of(com.razlom.block.MaskBlockEntity::new, MASK_ANCHOR.get()).build(null));

    // --- items ---
    public static final DeferredHolder<Item, Item> HAMMER = ITEMS.register("hammer", () -> new HammerItem(new Item.Properties().stacksTo(1).rarity(Rarity.RARE)));
    public static final DeferredHolder<Item, Item> LIGHT_HAMMER = ITEMS.register("light_hammer",
            () -> new HammerItem(new Item.Properties().stacksTo(1).rarity(Rarity.RARE)));
    public static final DeferredHolder<Item, Item> SPELLBINDER_STAFF = ITEMS.register("spellbinder_staff",
            () -> new Item(new Item.Properties().stacksTo(1)));
    public static final DeferredHolder<Item, Item> BINDING_STAFF = ITEMS.register("binding_staff",
            () -> new Item(new Item.Properties().stacksTo(1)));
    public static final DeferredHolder<Item, Item> HEAVY_SWORD = ITEMS.register("heavy_sword",
            () -> new Item(new Item.Properties().stacksTo(1)));
    public static final DeferredHolder<Item, Item> LONG_BOW = ITEMS.register("long_bow", () -> new Item(new Item.Properties().stacksTo(1)));
    public static final DeferredHolder<Item, Item> RIFT_PORTAL_ITEM = ITEMS.register("rift_portal", () -> new BlockItem(RIFT_PORTAL.get(), new Item.Properties()));
    public static final DeferredHolder<Item, Item> WEAPON_RACK_ITEM = ITEMS.register("weapon_rack", () -> new BlockItem(WEAPON_RACK.get(), new Item.Properties()));
    public static final DeferredHolder<Item, Item> FORGE_ALTAR_ITEM = ITEMS.register("forge_altar", () -> new BlockItem(FORGE_ALTAR.get(), new Item.Properties()));

    // --- entities ---
    public static final DeferredHolder<EntityType<?>, EntityType<SlagDroplet>> SLAG_DROPLET = ENTITIES.register("slag_droplet", () ->
            EntityType.Builder.of(SlagDroplet::new, MobCategory.MONSTER).sized(0.78F, 0.64F)
                    .clientTrackingRange(10).updateInterval(2).fireImmune().build("slag_droplet"));
    public static final DeferredHolder<EntityType<?>, EntityType<SlagDroplet>> SLAG_SPLINTER = ENTITIES.register("slag_splinter", () ->
            EntityType.Builder.of(SlagDroplet::new, MobCategory.MONSTER).sized(0.46F, 0.42F)
                    .clientTrackingRange(10).updateInterval(2).fireImmune().build("slag_splinter"));
    public static final DeferredHolder<EntityType<?>, EntityType<FurnaceHound>> FURNACE_HOUND = ENTITIES.register("furnace_hound", () ->
            EntityType.Builder.of(FurnaceHound::new, MobCategory.MONSTER).sized(0.86F, 0.85F)
                    .clientTrackingRange(10).updateInterval(2).fireImmune().build("furnace_hound"));
    public static final DeferredHolder<EntityType<?>, EntityType<UrnBearer>> URN_BEARER = ENTITIES.register("urn_bearer", () ->
            EntityType.Builder.of(UrnBearer::new, MobCategory.MONSTER).sized(0.65F, 1.85F)
                    .clientTrackingRange(10).updateInterval(2).fireImmune().build("urn_bearer"));
    public static final DeferredHolder<EntityType<?>, EntityType<NicheKeeper>> NICHE_KEEPER = ENTITIES.register("niche_keeper", () ->
            EntityType.Builder.of(NicheKeeper::new, MobCategory.MONSTER).sized(0.65F, 2.15F)
                    .clientTrackingRange(10).updateInterval(2).fireImmune().build("niche_keeper"));
    public static final DeferredHolder<EntityType<?>, EntityType<CoalImp>> BONE_SHARD = ENTITIES.register("bone_shard", () ->
            EntityType.Builder.of(CoalImp::new, MobCategory.MONSTER).sized(0.4F, 0.6F)
                    .clientTrackingRange(10).updateInterval(2).fireImmune().build("bone_shard"));
    public static final DeferredHolder<EntityType<?>, EntityType<com.razlom.entity.SlagGrabber>> SLAG_GRABBER = ENTITIES.register("slag_grabber", () ->
            EntityType.Builder.of(com.razlom.entity.SlagGrabber::new, MobCategory.MONSTER).sized(1.65F, 2.7F).eyeHeight(2.15F)
                    .clientTrackingRange(12).updateInterval(2).fireImmune().build("slag_grabber"));
    public static final DeferredHolder<EntityType<?>, EntityType<CoalImp>> COAL_IMP = ENTITIES.register("coal_imp", () ->
            EntityType.Builder.of(CoalImp::new, MobCategory.MONSTER).sized(0.9F, 1.2F).clientTrackingRange(10)
                    .fireImmune().build("coal_imp"));
    public static final DeferredHolder<EntityType<?>, EntityType<Founder>> FOUNDER = ENTITIES.register("founder", () ->
            EntityType.Builder.of(Founder::new, MobCategory.MONSTER).sized(0.6F * 1.15F, 1.95F * 1.15F).eyeHeight(1.74F * 1.15F)
                    .clientTrackingRange(10).fireImmune().build("founder"));
    public static final DeferredHolder<EntityType<?>, EntityType<Founder>> ELITE_FOUNDER = ENTITIES.register("elite_founder", () ->
            EntityType.Builder.of(Founder::new, MobCategory.MONSTER).sized(0.6F * 1.15F, 1.95F * 1.15F).eyeHeight(1.74F * 1.15F)
                    .clientTrackingRange(10).fireImmune().build("elite_founder"));
    public static final DeferredHolder<EntityType<?>, EntityType<SparkMage>> SPARK_MAGE = ENTITIES.register("spark_mage", () ->
            EntityType.Builder.of(SparkMage::new, MobCategory.MONSTER).sized(0.6F, 1.95F).clientTrackingRange(10)
                    .fireImmune().build("spark_mage"));
    public static final DeferredHolder<EntityType<?>, EntityType<com.razlom.entity.SoulArcher>> SOUL_ARCHER = ENTITIES.register("soul_archer", () ->
            EntityType.Builder.of(com.razlom.entity.SoulArcher::new, MobCategory.MONSTER).sized(0.6F, 1.99F).clientTrackingRange(10)
                    .fireImmune().build("soul_archer"));
    public static final DeferredHolder<EntityType<?>, EntityType<com.razlom.entity.SoulArcher>> VOLLEY_ARCHER = ENTITIES.register("volley_archer", () ->
            EntityType.Builder.of(com.razlom.entity.SoulArcher::new, MobCategory.MONSTER).sized(0.6F, 1.99F).clientTrackingRange(10)
                    .fireImmune().build("volley_archer"));
    public static final DeferredHolder<EntityType<?>, EntityType<com.razlom.entity.GraveWarden>> GRAVE_WARDEN = ENTITIES.register("grave_warden", () ->
            EntityType.Builder.of(com.razlom.entity.GraveWarden::new, MobCategory.MONSTER).sized(0.69f, 2.24f).eyeHeight(2)
                    .clientTrackingRange(10).fireImmune().build("grave_warden"));
    public static final DeferredHolder<EntityType<?>, EntityType<com.razlom.entity.GraveRinger>> GRAVE_RINGER = ENTITIES.register("grave_ringer", () ->
            EntityType.Builder.of(com.razlom.entity.GraveRinger::new, MobCategory.MONSTER).sized(0.6f, 1.95f)
                    .clientTrackingRange(10).fireImmune().build("grave_ringer"));
    public static final DeferredHolder<EntityType<?>, EntityType<com.razlom.entity.NameKeeper>> NAME_KEEPER = ENTITIES.register("name_keeper", () ->
            EntityType.Builder.of(com.razlom.entity.NameKeeper::new, MobCategory.MONSTER).sized(0.85f, 2.8f).eyeHeight(2.5f)
                    .clientTrackingRange(12).fireImmune().build("name_keeper"));
    public static final DeferredHolder<EntityType<?>, EntityType<com.razlom.entity.FrostArcher>> FROST_ARCHER = ENTITIES.register("frost_archer", () ->
            EntityType.Builder.of(com.razlom.entity.FrostArcher::new, MobCategory.MONSTER).sized(0.6f, 1.99f)
                    .clientTrackingRange(10).fireImmune().build("frost_archer"));
    public static final DeferredHolder<EntityType<?>, EntityType<com.razlom.entity.ChainHunter>> CHAIN_HUNTER = ENTITIES.register("chain_hunter", () ->
            EntityType.Builder.of(com.razlom.entity.ChainHunter::new, MobCategory.MONSTER).sized(0.6f, 1.99f)
                    .clientTrackingRange(10).fireImmune().build("chain_hunter"));
    public static final DeferredHolder<EntityType<?>, EntityType<com.razlom.entity.ChainHunter>> ELITE_CHAIN_HUNTER = ENTITIES.register("elite_chain_hunter", () ->
            EntityType.Builder.of(com.razlom.entity.ChainHunter::new, MobCategory.MONSTER).sized(0.6f, 1.99f)
                    .clientTrackingRange(10).fireImmune().build("elite_chain_hunter"));
    public static final DeferredHolder<EntityType<?>, EntityType<com.razlom.entity.EmberAcolyte>> EMBER_ACOLYTE = ENTITIES.register("ember_acolyte", () ->
            EntityType.Builder.of(com.razlom.entity.EmberAcolyte::new, MobCategory.MONSTER).sized(0.6f, 1.95f)
                    .clientTrackingRange(10).fireImmune().build("ember_acolyte"));
    public static final DeferredHolder<EntityType<?>, EntityType<com.razlom.entity.HealingOrb>> HEALING_ORB = ENTITIES.register("healing_orb", () ->
            EntityType.Builder.<com.razlom.entity.HealingOrb>of(com.razlom.entity.HealingOrb::new, MobCategory.MISC).sized(0.5F, 0.5F)
                    .clientTrackingRange(8).updateInterval(10).build("healing_orb"));
    public static final DeferredHolder<EntityType<?>, EntityType<ThrownHammer>> THROWN_HAMMER = ENTITIES.register("thrown_hammer", () ->
            EntityType.Builder.<ThrownHammer>of(ThrownHammer::new, MobCategory.MISC).sized(0.8F, 0.8F).clientTrackingRange(8)
                    .updateInterval(1).noSave().build("thrown_hammer"));
    public static final DeferredHolder<EntityType<?>, EntityType<BoonOrb>> BOON_ORB = ENTITIES.register("boon_orb", () ->
            EntityType.Builder.<BoonOrb>of(BoonOrb::new, MobCategory.MISC).sized(0.8F, 0.8F).clientTrackingRange(8)
                    .updateInterval(10).build("boon_orb"));

    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> TAB = TABS.register("main", () -> CreativeModeTab.builder()
            .title(Component.translatable("itemGroup.razlom"))
            .icon(() -> HAMMER.get().getDefaultInstance())
            .displayItems((p, out) -> {
                out.accept(HAMMER.get());
                out.accept(LIGHT_HAMMER.get());
                out.accept(SPELLBINDER_STAFF.get());
                out.accept(BINDING_STAFF.get());
                out.accept(HEAVY_SWORD.get());
                out.accept(RIFT_PORTAL_ITEM.get());
                out.accept(WEAPON_RACK_ITEM.get());
                out.accept(FORGE_ALTAR_ITEM.get());
            }).build());

    // --- damage types (data/razlom/damage_type/*.json) ---
    public static final ResourceKey<DamageType> DMG_THROW = dmg("throw");
    public static final ResourceKey<DamageType> DMG_STRIKE = dmg("strike");
    public static final ResourceKey<DamageType> DMG_LIGHTNING = dmg("lightning");
    public static final ResourceKey<DamageType> DMG_BURN = dmg("burn");
    public static final ResourceKey<DamageType> DMG_ENEMY = dmg("enemy");

    private static ResourceKey<DamageType> dmg(String name) {
        return ResourceKey.create(Registries.DAMAGE_TYPE, ResourceLocation.fromNamespaceAndPath(Razlom.MODID, name));
    }

    public static void register(IEventBus bus) {
        BLOCKS.register(bus);
        ITEMS.register(bus);
        ENTITIES.register(bus);
        BLOCK_ENTITIES.register(bus);
        TABS.register(bus);
    }

    private ModRegistry() {}
}
