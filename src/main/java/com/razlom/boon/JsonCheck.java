package com.razlom.boon;

import com.google.gson.JsonObject;
import net.minecraft.util.GsonHelper;

import java.util.Set;

/** Проверка полей JSON даров при загрузке: ошибка — дар не загружается, игра не падает при срабатывании. */
final class JsonCheck {
    static void num(JsonObject j, String key, boolean required, double min, double max) {
        if (!j.has(key)) {
            if (required) throw new IllegalArgumentException("нет поля " + key);
            return;
        }
        if (!GsonHelper.isNumberValue(j, key)) throw new IllegalArgumentException(key + " должно быть числом");
        double v = j.get(key).getAsDouble();
        if (!(v >= min && v <= max)) throw new IllegalArgumentException(key + " вне диапазона " + min + ".." + max + ": " + v);
    }

    static void integer(JsonObject j, String key, boolean required, int min, int max) {
        num(j, key, required, min, max);
        if (j.has(key) && j.get(key).getAsDouble() != Math.floor(j.get(key).getAsDouble())) {
            throw new IllegalArgumentException(key + " должно быть целым");
        }
    }

    static void oneOf(JsonObject j, String key, Set<String> allowed) {
        if (!j.has(key)) return;
        if (!GsonHelper.isStringValue(j, key) || !allowed.contains(j.get(key).getAsString())) {
            throw new IllegalArgumentException(key + " должно быть одним из " + allowed);
        }
    }

    private JsonCheck() {}
}
