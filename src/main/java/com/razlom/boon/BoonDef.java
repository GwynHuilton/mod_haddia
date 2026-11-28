package com.razlom.boon;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.razlom.run.RiftClass;
import com.razlom.run.WeaponId;
import javax.annotation.Nullable;
import java.util.EnumSet;
import java.util.Set;
import net.minecraft.util.GsonHelper;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Описание дара из data/&lt;ns&gt;/razlom_boons/&lt;id&gt;.json.
 * <pre>
 * { "school": "flame|storm|duo|soul", "slot": "strike|special|dash|cast|passive", "icon": "minecraft:blaze_powder",
 *   "rules": [ { "event": "hit", "conditions": [ {"type": "every_nth", "n": 3} ], "effects": [ {"type": "add_burn", "stacks": 1} ] } ] }
 * </pre>
 */
public record BoonDef(String id, School school, Slot slot, String icon, List<Rule> rules, Set<RiftClass> classes,
                      @Nullable WeaponId weapon) {
    public boolean availableFor(@Nullable RiftClass type) {
        return availableFor(type, null);
    }

    public boolean availableFor(@Nullable RiftClass type, @Nullable WeaponId equippedWeapon) {
        return (classes.isEmpty() || type != null && classes.contains(type))
                && (weapon == null || weapon == equippedWeapon && type == weapon.type());
    }

    /** Порядок не менять (номер уходит клиенту): новые школы — в конец. */
    public enum School { FLAME, STORM, DUO, SOUL, FROST, LIGHT, DECAY, POISON, SUMMON, VOID, SPACE }

    public enum Slot {
        STRIKE, SPECIAL, DASH, CAST, PASSIVE;

        public boolean isSlot() {
            return this != PASSIVE;
        }
    }

    public record Rule(BoonEvent event, List<JsonObject> conditions, List<JsonObject> effects) {}

    public static BoonDef parse(String id, JsonObject json) {
        School school = School.valueOf(GsonHelper.getAsString(json, "school").toUpperCase(Locale.ROOT));
        Slot slot = Slot.valueOf(GsonHelper.getAsString(json, "slot").toUpperCase(Locale.ROOT));
        String icon = GsonHelper.getAsString(json, "icon", "minecraft:nether_star");
        List<Rule> rules = new ArrayList<>();
        for (JsonElement el : GsonHelper.getAsJsonArray(json, "rules")) {
            JsonObject r = el.getAsJsonObject();
            BoonEvent event = BoonEvent.parse(GsonHelper.getAsString(r, "event"));
            rules.add(new Rule(event, objects(r, "conditions"), objects(r, "effects")));
        }
        for (Rule r : rules) {
            for (JsonObject c : r.conditions()) BoonConditions.validate(c);
            for (JsonObject e : r.effects()) BoonEffects.validate(e);
        }
        var classes = EnumSet.noneOf(RiftClass.class);
        if (json.has("classes")) {
            for (var value : GsonHelper.getAsJsonArray(json, "classes")) {
                classes.add(RiftClass.valueOf(value.getAsString().toUpperCase(Locale.ROOT)));
            }
        }
        WeaponId weapon = json.has("weapon")
                ? WeaponId.valueOf(GsonHelper.getAsString(json, "weapon").toUpperCase(Locale.ROOT)) : null;
        if (weapon != null && !classes.isEmpty() && !classes.contains(weapon.type())) {
            throw new IllegalArgumentException("оружие недоступно указанному классу: " + weapon);
        }
        return new BoonDef(id, school, slot, icon, List.copyOf(rules), Set.copyOf(classes), weapon);
    }

    private static List<JsonObject> objects(JsonObject o, String key) {
        List<JsonObject> list = new ArrayList<>();
        if (!o.has(key)) return list;
        JsonArray arr = GsonHelper.getAsJsonArray(o, key);
        for (JsonElement e : arr) list.add(e.getAsJsonObject());
        return list;
    }

    public String nameKey() {
        return "boon." + id.replace(':', '.');
    }

    public String descKey() {
        return nameKey() + ".desc";
    }
}
