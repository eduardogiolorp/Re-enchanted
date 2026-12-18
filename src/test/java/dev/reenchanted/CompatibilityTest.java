package dev.reenchanted;

import java.util.List;
import net.minecraft.SharedConstants;
import net.minecraft.core.registries.Registries;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.data.registries.VanillaRegistries;
import net.minecraft.server.Bootstrap;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.LivingEntity;
import static org.mockito.Mockito.*;
import static dev.reenchanted.ActiveAbilities.Action.*;

import static org.junit.jupiter.api.Assertions.*;

class CompatibilityTest {
    @BeforeAll static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test void everyVanillaEnchantmentCanBePlacedOnEveryNonAirItem() {
        var registry = VanillaRegistries.createLookup().lookupOrThrow(Registries.ENCHANTMENT);
        var all = registry.listElements().toList();
        assertEquals(43, all.size());
        var random = RandomSource.create(123);
        int tested = 0;
        for (var type : BuiltInRegistries.ITEM) {
            if (type == Items.AIR) continue;
            var held = new ItemStack(type);
            for (var enchantment : all) {
                var single = EnchantmentRoll.draw(new ItemStack(type), List.of(enchantment), random)
                        .orElseThrow().item();
                assertEquals(1, EnchantmentHelper.getEnchantmentsForCrafting(single).getLevel(enchantment));
                held = EnchantmentRoll.draw(held, List.of(enchantment), random).orElseThrow().item();
                assertEquals(1, EnchantmentHelper.getEnchantmentsForCrafting(held).getLevel(enchantment));
            }
            assertEquals(43, EnchantmentHelper.getEnchantmentsForCrafting(held).keySet().size());
            if (!held.is(Items.ENCHANTED_BOOK)) assertEquals(1, Vanilla.level(held, Enchantments.LUNGE));
            tested++;
        }
        assertTrue(tested > 1000);
        System.out.printf("Itens: %d, encantamentos: %d, pares: %d%n", tested, all.size(), tested * all.size());
    }

    @Test void lungeIsHorizontalBoundedAndScalesWithLevel() {
        var one = ActiveAbilities.impulse(new Vec3(1, 0, 0), 0, 1, false);
        var three = ActiveAbilities.impulse(new Vec3(1, 0, 0), 0, 3, false);
        assertTrue(three.x > one.x && one.x > 1);
        assertEquals(0, three.z, .001);
        assertEquals(three, ActiveAbilities.impulse(new Vec3(1, 0, 0), 0, 255, false));
        var up = ActiveAbilities.impulse(new Vec3(0, 1, 0), 0, 1, false);
        assertTrue(up.y < .5 && up.z > 1);
        var spin = ActiveAbilities.impulse(new Vec3(0, 1, 0), 0, 1, true);
        assertTrue(spin.y > 1 && spin.horizontalDistance() == 0);
    }

    @Test void pickaxeUsesRightClickAndBowsKeepOrdinaryUse() {
        var pick = spy(new ItemStack(Items.DIAMOND_PICKAXE));
        doReturn(true).when(pick).is(ItemTags.PICKAXES);
        assertEquals(LUNGE, ActiveAbilities.choose(ActiveAbilities.hasUse(pick), false, true, 1, 0, 0));
        assertEquals(PASS, ActiveAbilities.choose(true, false, true, 1, 0, 0));
        assertEquals(LUNGE, ActiveAbilities.choose(true, true, true, 1, 0, 0));
        assertEquals(THROW, ActiveAbilities.choose(false, true, true, 1, 1, 1));
        assertEquals(RIPTIDE, ActiveAbilities.choose(false, false, false, 1, 1, 1));
    }

    @Test void fallingSwordGetsBonusButMaceKeepsVanillaDamage() {
        var registry = VanillaRegistries.createLookup().lookupOrThrow(Registries.ENCHANTMENT);
        var density = registry.getOrThrow(Enchantments.DENSITY);
        var player = mock(ServerPlayer.class);
        var source = mock(DamageSource.class);
        when(source.getEntity()).thenReturn(player);
        when(source.is(DamageTypes.PLAYER_ATTACK)).thenReturn(true);
        var target = mock(LivingEntity.class);
        var sword = EnchantmentRoll.draw(new ItemStack(Items.IRON_SWORD), List.of(density),
                RandomSource.create(1)).orElseThrow().item();
        when(player.getMainHandItem()).thenReturn(sword);
        assertEquals(8f, Combat.adjust(target, source, 8f));
        player.fallDistance = 4;
        assertEquals(10.88f, Combat.adjust(target, source, 8f), .001);
        when(player.getMainHandItem()).thenReturn(sword.transmuteCopy(Items.MACE));
        assertEquals(8f, Combat.adjust(target, source, 8f));
    }

    @Test void rightClickWithPickaxeMovesPlayerThenEnforcesCooldown() {
        var registry = VanillaRegistries.createLookup().lookupOrThrow(Registries.ENCHANTMENT);
        var pick = spy(EnchantmentRoll.draw(new ItemStack(Items.DIAMOND_PICKAXE),
                List.of(registry.getOrThrow(Enchantments.LUNGE)), RandomSource.create(4)).orElseThrow().item());
        doReturn(true).when(pick).is(ItemTags.PICKAXES);
        doReturn(false).when(pick).is(ItemTags.SPEARS);
        var player = mock(ServerPlayer.class);
        var world = mock(ServerLevel.class);
        when(player.level()).thenReturn(world);
        when(player.isAlive()).thenReturn(true);
        when(player.isCreative()).thenReturn(true);
        when(player.getLookAngle()).thenReturn(new Vec3(1, 0, 0));
        when(player.getMainHandItem()).thenReturn(pick);
        when(player.getItemBySlot(EquipmentSlot.FEET)).thenReturn(ItemStack.EMPTY);
        var controls = new ActiveAbilities();
        assertSame(InteractionResult.PASS, controls.use(player, world, InteractionHand.OFF_HAND));
        assertSame(InteractionResult.SUCCESS, controls.use(player, world, InteractionHand.MAIN_HAND));
        assertTrue(player.hurtMarked);
        assertSame(InteractionResult.FAIL, controls.use(player, world, InteractionHand.MAIN_HAND));
        verify(player).setDeltaMovement(new Vec3(1.22, .12, 0));
        player.tickCount = 32;
        assertSame(InteractionResult.SUCCESS, controls.use(player, world, InteractionHand.MAIN_HAND));
        verify(player, times(2)).setDeltaMovement(any(Vec3.class));
    }
}
