package com.razlom.client;

import net.neoforged.neoforge.common.ModConfigSpec;

/** razlom-client.toml — частицы, тряска камеры, анимации. */
public final class RazlomClientConfig {
    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.DoubleValue PARTICLES;
    public static final ModConfigSpec.DoubleValue SHAKE;
    public static final ModConfigSpec.DoubleValue DASH_FOV;
    public static final ModConfigSpec.DoubleValue DASH_TILT;
    public static final ModConfigSpec.BooleanValue ANIMATIONS;
    public static final ModConfigSpec.BooleanValue OFFSCREEN_ARROWS;
    public static final ModConfigSpec.DoubleValue STRIKE_ANIM_SPEED;
    public static final ModConfigSpec.ConfigValue<String> INTRO;
    public static final ModConfigSpec.BooleanValue TITLE_MENU;
    public static final ModConfigSpec.BooleanValue POST_FX;

    static {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();
        PARTICLES = b.comment("Множитель количества частиц (0 — без частиц)").defineInRange("particles", 1.0, 0, 3);
        SHAKE = b.comment("Сила тряски камеры (0 — выключить)").defineInRange("screenShake", 1.0, 0, 3);
        DASH_FOV = b.comment("Рывок поля зрения при рывке, доля").defineInRange("dashFovKick", 0.12, 0, 0.5);
        DASH_TILT = b.comment("Наклон камеры при рывке вбок, градусы").defineInRange("dashTilt", 5.0, 0, 20);
        ANIMATIONS = b.comment("Анимации ударов от первого и третьего лица").define("animations", true);
        OFFSCREEN_ARROWS = b.comment("Стрелка у края экрана, когда враг вне обзора начал замах").define("offscreenArrows", true);
        STRIKE_ANIM_SPEED = b.comment("Скорость анимации удара").defineInRange("strikeAnimSpeed", 1.0, 0.25, 3);
        INTRO = b.comment("Заставка при появлении у маски: always — всегда, once — один раз за запуск игры, never — никогда")
                .define("intro", "always", o -> "always".equals(o) || "once".equals(o) || "never".equals(o));
        TITLE_MENU = b.comment("Своё главное меню в стиле некрополя (false — ванильное)").define("titleMenu", true);
        POST_FX = b.comment("Цветокоррекция, свечение и виньетка в Разломе").define("postFx", true);
        SPEC = b.build();
    }

    private RazlomClientConfig() {}
}
