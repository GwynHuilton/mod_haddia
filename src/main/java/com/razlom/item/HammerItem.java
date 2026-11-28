package com.razlom.item;

import net.minecraft.world.item.Item;

/**
 * Молот Разлома. Вне забега — обычный предмет. В забеге ЛКМ/ПКМ перехватываются клиентом и уходят командами на сервер.
 * Позы рук и оружия задаёт клиентское расширение (регистрируется на клиенте через RegisterClientExtensionsEvent).
 */
public class HammerItem extends Item {
    public HammerItem(Properties props) {
        super(props);
    }
}
