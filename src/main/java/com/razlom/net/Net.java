package com.razlom.net;

import com.razlom.Razlom;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import java.util.function.BiConsumer;

/** Сеть NeoForge: пакеты — CustomPacketPayload, обработчики выполняются в главном потоке. */
public final class Net {
    /** Дальность рассылки визуальных эффектов (блоков). */
    private static final double FX_RANGE = 96.0;

    public static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar r = event.registrar("28");
        // клиент → сервер
        c2s(r, Messages.Attack.TYPE, Messages.Attack.CODEC, Messages.Attack::handle);
        c2s(r, Messages.Special.TYPE, Messages.Special.CODEC, Messages.Special::handle);
        c2s(r, Messages.Dash.TYPE, Messages.Dash.CODEC, Messages.Dash::handle);
        c2s(r, Messages.ClassPick.TYPE, Messages.ClassPick.CODEC, Messages.ClassPick::handle);
        s2c(r, Messages.ClassChoice.TYPE, Messages.ClassChoice.CODEC);
        c2s(r, Messages.PickBoon.TYPE, Messages.PickBoon.CODEC, Messages.PickBoon::handle);
        c2s(r, Messages.BoonAction.TYPE, Messages.BoonAction.CODEC, Messages.BoonAction::handle);
        c2s(r, Messages.BoonMenu.TYPE, Messages.BoonMenu.CODEC, Messages.BoonMenu::handle);
        c2s(r, Messages.ChooseLoot.TYPE, Messages.ChooseLoot.CODEC, Messages.ChooseLoot::handle);
        // сервер → клиент: обработка только через мост к клиентскому коду
        s2c(r, Messages.RunState.TYPE, Messages.RunState.CODEC);
        s2c(r, Messages.Hud.TYPE, Messages.Hud.CODEC);
        s2c(r, Messages.Strike.TYPE, Messages.Strike.CODEC);
        s2c(r, Messages.Telegraph.TYPE, Messages.Telegraph.CODEC);
        s2c(r, Messages.Fx.TYPE, Messages.Fx.CODEC);
        s2c(r, Messages.BoonOffer.TYPE, Messages.BoonOffer.CODEC);
        s2c(r, Messages.LootOffer.TYPE, Messages.LootOffer.CODEC);
        s2c(r, Messages.Summary.TYPE, Messages.Summary.CODEC);
        s2c(r, Messages.DashReject.TYPE, Messages.DashReject.CODEC);
        s2c(r, Messages.Intro.TYPE, Messages.Intro.CODEC);
    }

    private static <M extends CustomPacketPayload> void c2s(PayloadRegistrar r, CustomPacketPayload.Type<M> type,
                                                            StreamCodec<FriendlyByteBuf, M> codec, BiConsumer<M, ServerPlayer> handler) {
        r.playToServer(type, codec, (msg, ctx) -> {
            if (ctx.player() instanceof ServerPlayer sp) handler.accept(msg, sp);
        });
    }

    private static <M extends CustomPacketPayload> void s2c(PayloadRegistrar r, CustomPacketPayload.Type<M> type,
                                                            StreamCodec<FriendlyByteBuf, M> codec) {
        r.playToClient(type, codec, (msg, ctx) -> Razlom.proxy().handle(msg));
    }

    public static void toServer(CustomPacketPayload msg) {
        PacketDistributor.sendToServer(msg);
    }

    public static void toPlayer(ServerPlayer player, CustomPacketPayload msg) {
        if (!isFake(player)) PacketDistributor.sendToPlayer(player, msg);
    }

    /** Игрокам рядом с сущностью (кроме игроков-заглушек GameTest). */
    public static void toTracking(Entity entity, CustomPacketPayload msg) {
        send(entity, msg, false);
    }

    public static void toTrackingAndSelf(Entity entity, CustomPacketPayload msg) {
        send(entity, msg, true);
    }

    private static void send(Entity entity, CustomPacketPayload msg, boolean self) {
        if (!(entity.level() instanceof ServerLevel level)) return;
        for (ServerPlayer p : level.players()) {
            if (p == entity && !self) continue;
            if (isFake(p) || p.distanceToSqr(entity) > FX_RANGE * FX_RANGE) continue;
            PacketDistributor.sendToPlayer(p, msg);
        }
    }

    /** Игроки-заглушки GameTest не имеют настоящего соединения. */
    public static boolean isFake(ServerPlayer p) {
        return p.connection == null || p.connection.getConnection() == null || p.connection.getConnection().channel() == null
                || p.connection.getConnection().channel() instanceof io.netty.channel.embedded.EmbeddedChannel;
    }

    private Net() {}
}
