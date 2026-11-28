package com.razlom.run;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.razlom.Razlom;
import com.razlom.net.Net;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.TextColor;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.GsonHelper;
import net.minecraft.util.RandomSource;
import net.minecraft.util.profiling.ProfilerFiller;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Страж — маски, которые говорят с игроком при входе в комнату (в духе масок Hotline Miami, тексты свои).
 * Реплики: data/razlom/razlom_guardian/&lt;имя&gt;.json, {"lines": [{"mask": "funeral|cracked|cast", "text": "..."}]}.
 * Имя файла — путь раскладки (arena_01), иначе тип комнаты (combat), иначе any.
 * Показ — ванильный заголовок: имя маски сверху, реплика снизу. Клиентского кода нет.
 */
public final class Guardian extends SimpleJsonResourceReloadListener {
    public static final Guardian INSTANCE = new Guardian();
    /** Реплики длиннее не влезают в строку подзаголовка. */
    public static final int MAX_LEN = 64;

    public enum Mask {
        FUNERAL("Погребальная маска", 0x3FD6C8),
        CRACKED("Треснувшая маска", 0xC2412D),
        CAST("Литая маска", 0xD08A3C);

        public final String title;
        public final int color;

        Mask(String title, int color) {
            this.title = title;
            this.color = color;
        }
    }

    public record Line(Mask mask, String text) {}

    private static volatile Map<String, List<Line>> lines = Map.of();

    private Guardian() {
        super(new Gson(), "razlom_guardian");
    }

    @Override
    protected void apply(Map<ResourceLocation, JsonElement> map, ResourceManager rm, ProfilerFiller prof) {
        Map<String, List<Line>> out = new HashMap<>();
        int n = 0;
        for (var e : map.entrySet()) {
            try {
                List<Line> list = parse(e.getValue().getAsJsonObject());
                out.put(e.getKey().getPath(), list);
                n += list.size();
            } catch (RuntimeException ex) {
                Razlom.LOG.error("Razlom: guardian {} skipped: {}", e.getKey(), ex.getMessage());
            }
        }
        lines = Map.copyOf(out);
        Razlom.LOG.info("Razlom: loaded {} guardian lines", n);
    }

    public static List<Line> parse(JsonObject j) {
        List<Line> list = new ArrayList<>();
        for (JsonElement el : GsonHelper.getAsJsonArray(j, "lines")) {
            JsonObject o = el.getAsJsonObject();
            String m = GsonHelper.getAsString(o, "mask");
            Mask mask;
            try {
                mask = Mask.valueOf(m.toUpperCase(java.util.Locale.ROOT));
            } catch (IllegalArgumentException ex) {
                throw new IllegalArgumentException("нет маски " + m + " (funeral, cracked, cast)");
            }
            String text = GsonHelper.getAsString(o, "text");
            if (text.isBlank() || text.length() > MAX_LEN) throw new IllegalArgumentException("реплика 1.." + MAX_LEN + " символов: " + text);
            list.add(new Line(mask, text));
        }
        if (list.isEmpty()) throw new IllegalArgumentException("нужна хотя бы одна реплика");
        return List.copyOf(list);
    }

    /** Реплика для комнаты или null, если для неё ничего нет. */
    @Nullable
    public static Line pick(RoomLayout layout, RandomSource random) {
        String path = layout.id().contains(":") ? layout.id().substring(layout.id().indexOf(':') + 1) : layout.id();
        List<Line> list = lines.get(path);
        if (list == null) list = lines.get(layout.extra().type());
        if (list == null) list = lines.get("any");
        return list == null || list.isEmpty() ? null : list.get(random.nextInt(list.size()));
    }

    public static int count() {
        return lines.values().stream().mapToInt(List::size).sum();
    }

    /** Реплика по ключу (имя файла без .json), например inferno_door. */
    public static void speakKey(ServerPlayer p, String key) {
        List<Line> list = lines.get(key);
        if (list != null && !list.isEmpty()) show(p, list.get(p.getRandom().nextInt(list.size())));
    }

    /** Реплика остаётся в истории сообщений и переносится по ширине окна. */
    public static void speak(ServerPlayer p, RoomLayout layout) {
        Line line = pick(layout, p.getRandom());
        if (line != null) show(p, line);
    }

    private static void show(ServerPlayer p, Line line) {
        if (Net.isFake(p)) return;
        p.sendSystemMessage(Component.literal(line.mask().title + ": ")
                .withStyle(s -> s.withColor(TextColor.fromRgb(line.mask().color)))
                .append(Component.literal("«" + line.text() + "»")
                        .withStyle(s -> s.withColor(TextColor.fromRgb(0xE8DCC8)))));
    }
}
