package dev.reenchanted;

import java.util.Comparator;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import static dev.reenchanted.Vanilla.level;
import static net.minecraft.world.item.enchantment.Enchantments.*;

public final class Combat {
    private static final java.util.Map<ServerPlayer, Integer> windReady = new java.util.WeakHashMap<>();

    private static void launch(ServerPlayer p, ItemStack weapon) {
        int rank = level(weapon, WIND_BURST);
        if (rank == 0 || weapon.is(Items.MACE) || p.isPassenger() || p.isFallFlying()
                || p.fallDistance >= 1.5 || p.tickCount < windReady.getOrDefault(p, 0)) return;
        windReady.put(p, p.tickCount + 40);
        p.setDeltaMovement(p.getDeltaMovement().horizontal().add(0, .65 + rank * .16, 0));
        p.hurtMarked = true;
        p.resetFallDistance();
        p.playSound(net.minecraft.sounds.SoundEvents.BREEZE_WIND_CHARGE_BURST.value(), .7f, 1.25f);
        p.level().sendParticles(ParticleTypes.GUST_EMITTER_SMALL, p.getX(), p.getY(), p.getZ(), 1, 0,0,0,0);
    }
    // Dano lateral não pode gerar outra corrente de golpes nem novos bônus.
    private static final ThreadLocal<Boolean> SECONDARY = ThreadLocal.withInitial(() -> false);

    static void register() {
        ServerLivingEntityEvents.AFTER_DAMAGE.register((target, source, base, taken, blocked) -> {
            if (SECONDARY.get()) return;
            if (blocked && target instanceof ServerPlayer defender && source.getEntity() instanceof LivingEntity foe
                    && canHit(defender, foe) && defender.getUseItem().is(Items.SHIELD)) {
                var shield = defender.getUseItem();
                float reflect = defender.getRandom().nextFloat() < .12 * level(shield, FORTUNE) ? Math.min(8, base * .5f) : 0;
                if (level(shield, CHANNELING) > 0) reflect += 3;
                if (reflect > 0) {
                    SECONDARY.set(true);
                    try { foe.hurtServer(defender.level(), defender.damageSources().thorns(defender), reflect); }
                    finally { SECONDARY.remove(); }
                }
            }
            if (blocked || taken <= 0) return;
            if (target instanceof ServerPlayer defender && source.getEntity() instanceof LivingEntity aggressor
                    && canHit(defender, aggressor)) repel(defender);
            if (!(source.getEntity() instanceof ServerPlayer p) || target == p) return;
            boolean direct = melee(source);
            if (!direct && !source.is(DamageTypeTags.IS_PROJECTILE)) return;
            var weapon = direct ? p.getMainHandItem() : source.getWeaponItem();
            if (weapon == null || !weapon.isEnchanted()) return;
            int frost = level(weapon, FROST_WALKER);
            if (frost > 0) {
                target.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 25 + frost * 15, frost), p);
                target.setTicksFrozen(Math.max(target.getTicksFrozen(), 60 * frost));
                p.level().sendParticles(ParticleTypes.SNOWFLAKE, target.getX(), target.getY() + 1,
                        target.getZ(), 12, .35, .45, .35, .02);
            }
            if (!direct && level(weapon, CHANNELING) > 0 && p.level().canSeeSky(target.blockPosition())) {
                var flash = EntityType.LIGHTNING_BOLT.create(p.level(), EntitySpawnReason.TRIGGERED);
                if (flash != null) {
                    flash.setVisualOnly(true);
                    flash.setPos(target.position());
                    p.level().addFreshEntity(flash);
                    target.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 25, 2), p);
                }
            }
            if (!direct) return;
            launch(p, weapon);
            int feather = level(weapon, FEATHER_FALLING);
            if (feather > 0) {
                target.push(0, .28 + .13 * feather, 0);
                target.hurtMarked = true;
            }
            if (level(weapon, FLAME) > 0) target.igniteForSeconds(3);
            int pull = level(weapon, LURE);
            int punch = level(weapon, PUNCH);
            if (pull > 0 || punch > 0) {
                var dir = target.position().subtract(p.position()).horizontal().normalize();
                target.push(dir.scale(.36 * punch - .24 * pull));
                target.hurtMarked = true;
            }
            if (level(weapon, CHANNELING) > 0 && p.level().canSeeSky(target.blockPosition())) {
                var bolt = EntityType.LIGHTNING_BOLT.create(p.level(), EntitySpawnReason.TRIGGERED);
                if (bolt != null) {
                    bolt.setVisualOnly(true);
                    bolt.setPos(target.position());
                    p.level().addFreshEntity(bolt);
                }
            }
            if (isSmash(p, weapon)) {
                p.resetFallDistance();
                p.level().sendParticles(ParticleTypes.GUST, target.getX(), target.getY() + .25,
                        target.getZ(), 4, .5, .1, .5, 0);
            }
            if (level(weapon, MULTISHOT) > 0) sideHits(p, target, taken);
        });
        ServerLivingEntityEvents.AFTER_DEATH.register((victim, source) -> {
            if (source.getEntity() instanceof ServerPlayer p && victim != p && melee(source)) {
                var held = p.getMainHandItem();
                if (!SECONDARY.get()) launch(p, held);
                if (!held.isDamageableItem() && level(held, MENDING) > 0) p.heal(1f);
                if (isSmash(p, held)) p.resetFallDistance();
            }
        });
    }

    static boolean canHit(ServerPlayer p, LivingEntity other) {
        return other != p && other.isAlive() && other.isAttackable() && !other.isSpectator()
                && !other.isInvulnerable() && !p.isAlliedTo(other)
                && (!(other instanceof Player victim) || (!victim.isCreative() && p.canHarmPlayer(victim)));
    }

    private static boolean melee(DamageSource source) {
        return source.is(DamageTypes.PLAYER_ATTACK) || source.is(DamageTypes.MACE_SMASH);
    }

    private static boolean isSmash(ServerPlayer p, ItemStack held) {
        return !held.is(Items.MACE) && p.fallDistance > 1.5 && !p.isFallFlying() && level(held, DENSITY) > 0;
    }

    public static float adjust(LivingEntity target, DamageSource source, float damage) {
        if (damage <= 0 || source.is(DamageTypeTags.BYPASSES_ENCHANTMENTS)
                || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return damage;
        if (source.getEntity() instanceof ServerPlayer p && melee(source) && !SECONDARY.get()) {
            var held = p.getMainHandItem();
            double bonus = .10 * level(held, POWER);
            bonus += Math.min(.32, .004 * target.getArmorValue() * level(held, PIERCING));
            if (isSmash(p, held)) bonus += Math.min(2, .09 * p.fallDistance * level(held, DENSITY));
            if (level(held, CHANNELING) > 0 && p.level().canSeeSky(target.blockPosition())) {
                bonus += p.level().isThundering() ? .65 : .2;
            }
            damage *= (float) (1 + bonus);
        }
        if (target instanceof ServerPlayer p) {
            var held = p.getMainHandItem();
            int points = level(held, PROTECTION);
            if (source.is(DamageTypeTags.IS_FIRE)) points += 2 * level(held, FIRE_PROTECTION);
            if (source.is(DamageTypeTags.IS_EXPLOSION)) points += 2 * level(held, BLAST_PROTECTION);
            if (source.is(DamageTypeTags.IS_PROJECTILE)) points += 2 * level(held, PROJECTILE_PROTECTION);
            if (source.is(DamageTypeTags.IS_FALL)) points += 3 * level(held, FEATHER_FALLING);
            damage *= 1 - .04f * Math.min(points, 12);
        }
        return damage;
    }

    private static void sideHits(ServerPlayer p, LivingEntity target, float damage) {
        var nearby = p.level().getEntitiesOfClass(LivingEntity.class, target.getBoundingBox().inflate(2.5, 1, 2.5),
                other -> other != target && canHit(p, other) && p.distanceToSqr(other) <= 25 && p.hasLineOfSight(other));
        nearby.sort(Comparator.comparingDouble(e -> target.distanceToSqr(e)));
        SECONDARY.set(true);
        try {
            for (int i = 0; i < Math.min(2, nearby.size()); i++) {
                var other = nearby.get(i);
                other.hurtServer(p.level(), p.damageSources().playerAttack(p), Math.min(6f, damage * .45f));
                p.level().sendParticles(ParticleTypes.SWEEP_ATTACK, other.getX(), other.getY() + 1,
                        other.getZ(), 1, 0, 0, 0, 0);
            }
        } finally {
            SECONDARY.remove();
        }
    }

    private static void repel(ServerPlayer p) {
        int rank = level(p.getItemBySlot(EquipmentSlot.CHEST), KNOCKBACK);
        if (rank == 0) return;
        for (var other : p.level().getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(3),
                entity -> canHit(p, entity) && p.hasLineOfSight(entity))) {
            other.knockback(.45 * rank, p.getX() - other.getX(), p.getZ() - other.getZ());
            other.hurtMarked = true;
        }
        p.level().sendParticles(ParticleTypes.GUST, p.getX(), p.getY() + .6, p.getZ(), 5, 1, .2, 1, 0);
    }
}
