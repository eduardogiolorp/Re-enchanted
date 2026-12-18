package dev.reenchanted.mixin;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.Consumable;
import net.minecraft.world.item.enchantment.Enchantments;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(Consumable.class)
abstract class FoodMixin {
    @WrapWithCondition(method = "onConsume", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/item/ItemStack;consume(ILnet/minecraft/world/entity/LivingEntity;)V"))
    private boolean reenchanted$consume(ItemStack stack, int count, LivingEntity user) {
        if (!(user instanceof ServerPlayer p) || p.isCreative() || !stack.has(DataComponents.FOOD)
                || stack.has(DataComponents.USE_REMAINDER)) return true;
        return stack.getEnchantments().keySet().stream().noneMatch(e -> e.is(Enchantments.INFINITY))
                || p.getRandom().nextInt(4) != 0;
    }
}
