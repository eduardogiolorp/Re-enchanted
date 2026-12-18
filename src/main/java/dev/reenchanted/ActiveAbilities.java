package dev.reenchanted;

import java.util.WeakHashMap;
import java.util.Map;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.Vec3;

import static dev.reenchanted.Vanilla.level;
import static net.minecraft.world.item.enchantment.Enchantments.*;

final class ActiveAbilities {
    private final Map<ServerPlayer, Integer> ready = new WeakHashMap<>();
    private final Map<ServerPlayer, Action> preferred = new WeakHashMap<>();

    int cycle(ServerPlayer p) {
        var item = p.getMainHandItem();
        var feet = p.getItemBySlot(EquipmentSlot.FEET);
        var list = new java.util.ArrayList<Action>();
        if (level(item, LUNGE) > 0) list.add(Action.LUNGE);
        if (level(item, WIND_BURST) > 0 && item.is(ItemTags.PICKAXES)) list.add(Action.BURST);
        if (level(item, RIPTIDE) + level(feet, RIPTIDE) > 0) list.add(Action.RIPTIDE);
        if (level(item, LOYALTY) > 0) list.add(Action.THROW);
        list.add(Action.PASS);
        var next = list.get((list.indexOf(preferred.get(p)) + 1) % list.size());
        preferred.put(p, next);
        p.displayClientMessage(Component.literal("✦ " + switch (next) {
            case LUNGE -> "Lunge";
            case RIPTIDE -> "Riptide";
            case THROW -> "Lealdade";
            case BURST -> "Rajada 3 × 3";
            case PASS -> "Automático";
        }), true);
        return 1;
    }

    void tick(net.minecraft.server.MinecraftServer server) {
        if (server.isPaused()) return;
        for (var p : server.getPlayerList().getPlayers()) {
            Adaptive.tick(p);
            Integer end = ready.get(p);
            if (end == null) continue;
            int left = end - p.tickCount;
            if (left <= 0) {
                ready.remove(p);
                p.displayClientMessage(Component.literal("§a✦ Pronto"), true);
            } else if (left % 4 == 0) p.displayClientMessage(Component.literal("§d✦ %.1f s".formatted(left / 20f)), true);
        }
    }

    void clear() { ready.clear(); bootsReady.clear(); preferred.clear(); }
    void leave(ServerPlayer player) { ready.remove(player); bootsReady.remove(player); preferred.remove(player); }

    void register() {
        UseItemCallback.EVENT.register(this::use);
        net.fabricmc.fabric.api.event.player.UseBlockCallback.EVENT.register((p, world, hand, hit) -> {
            var held = p.getMainHandItem();
            var state = world.getBlockState(hit.getBlockPos());
            if (!held.is(ItemTags.PICKAXES) || level(held, LOYALTY) + level(held, WIND_BURST) == 0
                    || state.hasBlockEntity() || !state.is(net.minecraft.tags.BlockTags.MINEABLE_WITH_PICKAXE))
                return InteractionResult.PASS;
            return use(p, world, hand);
        });
    }

    private final Map<ServerPlayer, Integer> bootsReady = new WeakHashMap<>();

    static Vec3 bootImpulse(float yaw, int dir, int rank) {
        return Vec3.directionFromRotation(0, yaw + 90 * dir).scale(1.12 + rank * .27).add(0, .13, 0);
    }

    int bootDash(ServerPlayer p, int dir) {
        var boots = p.getItemBySlot(EquipmentSlot.FEET);
        int rank = level(boots, LUNGE);
        if (rank == 0 || !p.isAlive() || p.isSpectator() || p.isPassenger() || p.isFallFlying()
                || p.isAutoSpinAttack() || p.tickCount < bootsReady.getOrDefault(p, 0)) return 0;
        bootsReady.put(p, p.tickCount + 32 - 4 * rank);
        p.setDeltaMovement(bootImpulse(p.getYRot(), dir, rank));
        p.hurtMarked = true;
        p.level().sendParticles(ParticleTypes.CLOUD, p.getX(), p.getY()+.2, p.getZ(), 16, .3, .12, .3, .08);
        p.playSound(SoundEvents.BREEZE_SLIDE, .85f, 1.1f);
        if (!p.isCreative()) boots.hurtAndBreak(1, p, EquipmentSlot.FEET);
        return 1;
    }

    InteractionResult use(net.minecraft.world.entity.player.Player player, net.minecraft.world.level.Level world,
                          InteractionHand hand) {
        if (hand != InteractionHand.MAIN_HAND || player.isSpectator() || !player.isAlive()
                || player.isPassenger() || player.isFallFlying() || player.isUsingItem()) return InteractionResult.PASS;
        var held = player.getMainHandItem();
        var boots = player.getItemBySlot(EquipmentSlot.FEET);
        int lunge = held.is(ItemTags.SPEARS) ? 0 : level(held, LUNGE);
        int burst = level(held, WIND_BURST);
        if (burst > 0 && !held.is(ItemTags.PICKAXES)) burst = 0;
        int loyalty = held.is(Items.TRIDENT) ? 0 : level(held, LOYALTY);
        int riptide = Math.max(level(boots, RIPTIDE), held.is(Items.TRIDENT) ? 0 : level(held, RIPTIDE));
        if (lunge + loyalty + riptide + burst == 0) return InteractionResult.PASS;
        var action = choose(hasUse(held), player.isShiftKeyDown(), player.onGround(), lunge, loyalty, riptide);
        if (burst > 0 || loyalty > 0 && held.is(ItemTags.PICKAXES))
            action = burst > 0 && !(player.isShiftKeyDown() && loyalty > 0) ? Action.BURST : Action.THROW;
        if (riptide > 0 && held.is(ItemTags.SWORDS) && !player.isShiftKeyDown()) action = Action.RIPTIDE;
        if (action != Action.PASS && player instanceof ServerPlayer p) {
            var selected = preferred.getOrDefault(p, Action.PASS);
            if (burst > 0 && loyalty > 0 && player.isShiftKeyDown()) action = Action.THROW;
            else if ((selected == Action.LUNGE && lunge > 0) || (selected == Action.RIPTIDE && riptide > 0)
                    || (selected == Action.THROW && loyalty > 0) || (selected == Action.BURST && burst > 0)) action = selected;
        }
        if (action == Action.PASS) return InteractionResult.PASS;
        if (player instanceof ServerPlayer serverPlayer) {
            if (cooldown(serverPlayer)) return InteractionResult.FAIL;
            if (action == Action.THROW || action == Action.BURST) {
                if (held.is(ItemTags.PICKAXES)) {
                    boolean wide = action == Action.BURST;
                    if (Adaptive.remote(serverPlayer, wide ? burst : loyalty, wide))
                        ready.put(serverPlayer, serverPlayer.tickCount + (wide ? 42 - burst * 4 : 16));
                } else {
                    throwEcho(serverPlayer, loyalty);
                    pay(serverPlayer, held, 32);
                }
            } else {
                boolean spin = action == Action.RIPTIDE;
                int strength = spin ? riptide : lunge;
                var costItem = spin && level(boots, RIPTIDE) > level(held, RIPTIDE) ? boots : held;
                if (spin && held.is(ItemTags.SWORDS)) {
                    serverPlayer.startAutoSpinAttack(20, 8f, held);
                    if (serverPlayer.onGround()) serverPlayer.move(net.minecraft.world.entity.MoverType.SELF, new Vec3(0, 1.2, 0));
                    serverPlayer.setDeltaMovement(serverPlayer.getLookAngle().scale(1.5 + .5 * strength));
                    serverPlayer.hurtMarked = true;
                    serverPlayer.playSound((strength == 3 ? SoundEvents.TRIDENT_RIPTIDE_3 : strength == 2
                            ? SoundEvents.TRIDENT_RIPTIDE_2 : SoundEvents.TRIDENT_RIPTIDE_1).value(), 1, 1);
                } else dash(serverPlayer, strength, spin);
                if (!spin && held.is(Items.SHIELD)) Adaptive.pulse(serverPlayer, 0, 1.1);
                pay(serverPlayer, costItem, spin ? 50 : 36 - strength * 4);
            }
        }
        return InteractionResult.SUCCESS;
    }

    enum Action { PASS, LUNGE, RIPTIDE, THROW, BURST }

    static Action choose(boolean nativeUse, boolean shift, boolean grounded, int lunge, int loyalty, int riptide) {
        if (nativeUse && !shift) return Action.PASS;
        if (loyalty > 0 && (lunge + riptide == 0 || (shift && !nativeUse))) return Action.THROW;
        if (riptide > 0 && (lunge == 0 || !grounded)) return Action.RIPTIDE;
        return lunge > 0 ? Action.LUNGE : Action.PASS;
    }

    static boolean hasUse(ItemStack item) {
        if (item.isEmpty() || item.is(ItemTags.PICKAXES) || item.is(ItemTags.SWORDS)
                || item.is(ItemTags.AXES) || item.is(ItemTags.SHOVELS) || item.is(ItemTags.HOES)
                || item.is(Items.MACE) || item.is(Items.STICK)) return false;
        return item.getUseAnimation() != ItemUseAnimation.NONE
                || item.has(net.minecraft.core.component.DataComponents.EQUIPPABLE)
                || item.getItem().getClass() != net.minecraft.world.item.Item.class
                && !(item.getItem() instanceof net.minecraft.world.item.BlockItem);
    }

    private boolean cooldown(ServerPlayer player) {
        int remaining = ready.getOrDefault(player, 0) - player.tickCount;
        if (remaining <= 0) return false;
        player.displayClientMessage(Component.literal("Recarga • %.1f s".formatted(remaining / 20f)), true);
        return true;
    }

    private void pay(ServerPlayer player, ItemStack stack, int ticks) {
        // Recarga por jogador, sem bloquear a mineração nem permitir reset por troca de slot.
        ready.put(player, player.tickCount + ticks);
        if (!player.isCreative()) {
            player.causeFoodExhaustion(0.45f);
            if (stack.isDamageableItem()) stack.hurtAndBreak(1, player,
                    stack == player.getMainHandItem() ? EquipmentSlot.MAINHAND : EquipmentSlot.FEET);
        }
    }

    static Vec3 impulse(Vec3 look, float yaw, int level, boolean spin) {
        int rank = Math.clamp(level, 1, 3);
        if (spin) return look.scale(1.05 + 0.35 * rank);
        Vec3 flat = look.horizontalDistanceSqr() < 0.001
                ? Vec3.directionFromRotation(0, yaw) : look.horizontal().normalize();
        return flat.scale(0.9 + rank * 0.32).add(0, Math.clamp(look.y * 0.55, 0.12, 0.48), 0);
    }

    private static void dash(ServerPlayer p, int rank, boolean spin) {
        var velocity = impulse(p.getLookAngle(), p.getYRot(), rank, spin);
        p.setDeltaMovement(velocity);
        p.hurtMarked = true;
        p.level().sendParticles(ParticleTypes.CLOUD, p.getX(), p.getY() + 0.4, p.getZ(), 12, .26, .18, .26, .06);
        var sound = spin ? SoundEvents.TRIDENT_RIPTIDE_1
                : rank >= 3 ? SoundEvents.LUNGE_3 : rank == 2 ? SoundEvents.LUNGE_2 : SoundEvents.LUNGE_1;
        p.playSound(sound.value(), 0.8f, 1f);
    }

    // A cópia é visual. O item real nunca vira entidade nem pode ser duplicado.
    private static void throwEcho(ServerPlayer p, int rank) {
        var world = p.level();
        var start = p.getEyePosition();
        var end = start.add(p.getLookAngle().scale(5 + 2 * rank));
        var wall = world.clip(new ClipContext(start, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
        end = wall.getLocation();
        var hit = ProjectileUtil.getEntityHitResult(p, start, end,
                p.getBoundingBox().expandTowards(end.subtract(start)).inflate(1),
                entity -> entity instanceof LivingEntity target && Combat.canHit(p, target), start.distanceToSqr(end));
        if (hit != null) {
            end = hit.getLocation();
            hit.getEntity().hurtServer(world, p.damageSources().playerAttack(p), 3f + rank);
        }
        for (int i = 1; i <= 16; i++) {
            var point = start.lerp(end, i / 16.0);
            world.sendParticles(ParticleTypes.ENCHANTED_HIT, point.x, point.y, point.z, 1, 0, 0, 0, 0);
        }
        p.playSound(SoundEvents.TRIDENT_RETURN, 0.7f, 1.3f);
    }
}
