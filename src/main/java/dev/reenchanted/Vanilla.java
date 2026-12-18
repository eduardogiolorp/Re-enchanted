package dev.reenchanted;

import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;

final class Vanilla {
    private Vanilla() {}

    // Lê os componentes já presentes no item, inclusive quando ele veio de outro mod ou /give.
    static int level(ItemStack item, ResourceKey<Enchantment> key) {
        if (item == null || item.isEmpty()) return 0;
        var enchants = item.getEnchantments();
        for (var entry : enchants.entrySet()) {
            if (entry.getKey().is(key)) {
                return Math.min(entry.getIntValue(), entry.getKey().value().getMaxLevel());
            }
        }
        return 0;
    }
}
