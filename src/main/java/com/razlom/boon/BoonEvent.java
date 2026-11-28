package com.razlom.boon;

import java.util.Locale;

/** События, на которые реагируют дары (поле "event" в JSON). */
public enum BoonEvent {
    /** Удар комбо, задевший хотя бы одного врага (один раз за удар). */
    STRIKE,
    /** Попадание удара комбо по врагу (на каждую цель). Удар с рывка тоже считается ударом. */
    HIT,
    /** Попадание удара с рывка по врагу (на каждую цель) — отдельный триггер. */
    DASH_STRIKE,
    /** Попадание особой атаки по врагу. */
    SPECIAL,
    /** Начало рывка. */
    DASH,
    /** Каст (с вехи 0.2). */
    CAST,
    /** Убийство врага. */
    KILL,
    /** Игрок получил урон. */
    HURT,
    /** Вход в комнату. */
    ROOM_ENTER,
    /** Расчёт исходящего урона: эффекты damage_mult меняют урон (цель — кто получает урон). */
    OUTGOING,
    /** Убийство врага опасностью своей арены. */
    ENVIRONMENT_KILL,
    FINISHER, RETURN_HIT, GUARD, ALLY_HIT;

    public static BoonEvent parse(String s) {
        return valueOf(s.toUpperCase(Locale.ROOT));
    }
}
