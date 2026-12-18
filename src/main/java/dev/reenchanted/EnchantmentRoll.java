package dev.reenchanted;

import java.util.List;
import java.util.Optional;
import net.minecraft.core.Holder;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.ItemEnchantments;

/** Prepara o resultado em uma cópia. Só o chamador altera o inventário. */
record EnchantmentRoll(ItemStack item, Holder<Enchantment> enchantment, int level) {
    static boolean hasSpace(ItemStack held, int freeSlot) {
        return held.getCount() <= 1 || freeSlot >= 0;
    }

    static ItemStack remainder(ItemStack held) {
        return held.getCount() > 1 ? held.copyWithCount(held.getCount() - 1) : ItemStack.EMPTY;
    }

    static Optional<EnchantmentRoll> draw(ItemStack original,
            List<Holder.Reference<Enchantment>> pool, RandomSource random) {
        if (original.isEmpty()) return Optional.empty();
        ItemStack item = original.is(Items.BOOK)
                ? original.transmuteCopy(Items.ENCHANTED_BOOK, 1)
                : original.copyWithCount(1);
        var current = EnchantmentHelper.getEnchantmentsForCrafting(item);
        // Ignora restrições de equipamento e exclusões mútuas, mas respeita o nível máximo.
        var available = pool.stream()
                .filter(e -> current.getLevel(e) < e.value().getMaxLevel())
                .toList();
        if (available.isEmpty()) return Optional.empty();

        var selected = available.get(random.nextInt(available.size()));
        int level = current.getLevel(selected) + 1;
        var updated = new ItemEnchantments.Mutable(current);
        updated.set(selected, level);
        EnchantmentHelper.setEnchantments(item, updated.toImmutable());
        return Optional.of(new EnchantmentRoll(item, selected, level));
    }
}
