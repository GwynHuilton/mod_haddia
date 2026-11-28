package com.razlom;

import com.mojang.logging.LogUtils;
import com.razlom.entity.CoalImp;
import com.razlom.entity.Founder;
import com.razlom.entity.SparkMage;
import com.razlom.net.Net;
import com.razlom.registry.ModRegistry;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.loading.FMLEnvironment;
import org.slf4j.Logger;

@net.neoforged.fml.common.Mod(Razlom.MODID)
public class Razlom {
    public static final String MODID = "razlom";
    public static final Logger LOG = LogUtils.getLogger();

    /** Мост к клиентскому коду. На выделенном сервере — пустая реализация, клиентские классы не загружаются. */
    public interface Proxy {
        default void handle(Object message) {}
        default void init(IEventBus modBus, ModContainer container) {}
    }

    private static Proxy proxy = new Proxy() {};

    public static Proxy proxy() {
        return proxy;
    }

    public Razlom(IEventBus modBus, ModContainer container) {
        ModRegistry.register(modBus);
        container.registerConfig(ModConfig.Type.COMMON, RazlomConfig.SPEC);
        modBus.addListener(Net::register);
        modBus.addListener(this::attributes);
        NeoForge.EVENT_BUS.register(com.razlom.run.ServerEvents.class);

        if (FMLEnvironment.dist == Dist.CLIENT) {
            try {
                proxy = (Proxy) Class.forName("com.razlom.client.ClientProxy").getDeclaredConstructor().newInstance();
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException("Не удалось загрузить клиентскую часть Разлома", e);
            }
            proxy.init(modBus, container);
        }
    }

    private void attributes(EntityAttributeCreationEvent event) {
        event.put(ModRegistry.SOUL_ARCHER.get(), com.razlom.entity.SoulArcher.createAttributes().build());
        event.put(ModRegistry.SLAG_GRABBER.get(), com.razlom.entity.SlagGrabber.createAttributes().build());
        event.put(ModRegistry.SLAG_DROPLET.get(), com.razlom.entity.SlagDroplet.attributes().build());
        event.put(ModRegistry.SLAG_SPLINTER.get(), com.razlom.entity.SlagDroplet.attributes().build());
        event.put(ModRegistry.FURNACE_HOUND.get(), com.razlom.entity.FurnaceHound.attributes().build());
        event.put(ModRegistry.URN_BEARER.get(), com.razlom.entity.UrnBearer.attributes().build());
        event.put(ModRegistry.NICHE_KEEPER.get(), com.razlom.entity.NicheKeeper.attributes().build());
        event.put(ModRegistry.BONE_SHARD.get(), com.razlom.entity.CoalImp.createAttributes().build());
        event.put(ModRegistry.COAL_IMP.get(), CoalImp.createAttributes().build());
        event.put(ModRegistry.GRAVE_WARDEN.get(), Founder.createAttributes().build());
        event.put(ModRegistry.GRAVE_RINGER.get(), SparkMage.createAttributes().build());
        event.put(ModRegistry.NAME_KEEPER.get(), SparkMage.createAttributes().build());
        event.put(ModRegistry.FROST_ARCHER.get(), com.razlom.entity.SoulArcher.createAttributes().build());
        event.put(ModRegistry.CHAIN_HUNTER.get(), com.razlom.entity.SoulArcher.createAttributes().build());
        event.put(ModRegistry.ELITE_CHAIN_HUNTER.get(), com.razlom.entity.SoulArcher.createAttributes().build());
        event.put(ModRegistry.EMBER_ACOLYTE.get(), SparkMage.createAttributes().build());
        event.put(ModRegistry.FOUNDER.get(), Founder.createAttributes().build());
        event.put(ModRegistry.ELITE_FOUNDER.get(), Founder.createAttributes().build());
        event.put(ModRegistry.VOLLEY_ARCHER.get(), com.razlom.entity.SoulArcher.createAttributes().build());
        event.put(ModRegistry.SPARK_MAGE.get(), SparkMage.createAttributes().build());
    }
}
