package dev.reenchanted;

import java.util.List;
import net.minecraft.SharedConstants;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.registries.VanillaRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.Bootstrap;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class EnchantmentRollTest {
    private static Holder.Reference<Enchantment> sharpness, smite, mending;
    private final RandomSource random = RandomSource.create(42);

    @BeforeAll static void vanilla() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        var registry = VanillaRegistries.createLookup().lookupOrThrow(Registries.ENCHANTMENT);
        sharpness = registry.getOrThrow(Enchantments.SHARPNESS);
        smite = registry.getOrThrow(Enchantments.SMITE);
        mending = registry.getOrThrow(Enchantments.MENDING);
    }

    @Test void incompatibleEnchantmentsStackOnASingleNamedStick() {
        var sticks = new ItemStack(Items.STICK, 64);
        sticks.set(DataComponents.CUSTOM_NAME, Component.literal("Galho"));
        var first = EnchantmentRoll.draw(sticks, List.of(sharpness), random).orElseThrow().item();
        var second = EnchantmentRoll.draw(first, List.of(smite), random).orElseThrow().item();
        assertEquals(64, sticks.getCount());
        assertFalse(sticks.isEnchanted());
        assertEquals(1, second.getCount());
        assertEquals("Galho", second.getHoverName().getString());
        assertEquals(1, second.getEnchantments().getLevel(sharpness));
        assertEquals(1, second.getEnchantments().getLevel(smite));
    }

    @Test void duplicateUpgradesAndSkipsMaxedEnchantments() {
        var item = new ItemStack(Items.IRON_SWORD);
        item.setDamageValue(42);
        for (int level = 1; level <= 5; level++) {
            item = EnchantmentRoll.draw(item, List.of(sharpness), random).orElseThrow().item();
            assertEquals(level, item.getEnchantments().getLevel(sharpness));
            assertEquals(42, item.getDamageValue());
        }
        assertTrue(EnchantmentRoll.draw(item, List.of(sharpness), random).isEmpty());
        assertEquals(mending, EnchantmentRoll.draw(item, List.of(sharpness, mending), random)
                .orElseThrow().enchantment());
    }

    @Test void booksUseStoredEnchantments() {
        var book = new ItemStack(Items.BOOK, 2);
        var result = EnchantmentRoll.draw(book, List.of(mending), random).orElseThrow().item();
        assertTrue(result.is(Items.ENCHANTED_BOOK));
        assertEquals(1, result.get(DataComponents.STORED_ENCHANTMENTS).getLevel(mending));
        assertTrue(EnchantmentRoll.draw(result, List.of(mending), random).isEmpty());
        assertEquals(2, book.getCount());
    }

    @Test void emptyHandAndEmptyPoolReturnNothing() {
        assertTrue(EnchantmentRoll.draw(ItemStack.EMPTY, List.of(mending), random).isEmpty());
        assertTrue(EnchantmentRoll.draw(new ItemStack(Items.STICK), List.of(), random).isEmpty());
    }

    @Test void fullInventoryOnlyBlocksStacksAndRemainderKeepsItsData() {
        var stack = new ItemStack(Items.STICK, 64);
        stack.set(DataComponents.CUSTOM_NAME, Component.literal("Galho"));
        assertFalse(EnchantmentRoll.hasSpace(stack, -1));
        assertTrue(EnchantmentRoll.hasSpace(stack, 0));
        var rest = EnchantmentRoll.remainder(stack);
        assertEquals(63, rest.getCount());
        assertTrue(ItemStack.isSameItemSameComponents(stack, rest));
        assertEquals(64, stack.getCount());
        var single = stack.copyWithCount(1);
        assertTrue(EnchantmentRoll.hasSpace(single, -1));
        assertTrue(EnchantmentRoll.remainder(single).isEmpty());
    }
}
