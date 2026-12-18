package dev.reenchanted.mixin;

import dev.reenchanted.Combat;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LivingEntity.class)
abstract class DamageMixin {
    // Ajusta o acerto original sem causar um segundo evento de dano.
    @Inject(method = "getDamageAfterMagicAbsorb", at = @At("RETURN"), cancellable = true)
    private void reenchanted$modify(DamageSource source, float amount, CallbackInfoReturnable<Float> cir) {
        float original = cir.getReturnValueF();
        float result = Combat.adjust((LivingEntity) (Object) this, source, original);
        if (result != original) cir.setReturnValue(result);
    }
}
