package dev.reenchanted;

import java.util.Set;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.tags.BlockTags;
import java.util.WeakHashMap;
import java.util.Collections;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.ClipContext;
import static dev.reenchanted.Vanilla.level;
import static net.minecraft.world.item.enchantment.Enchantments.*;

final class Adaptive {
    private static final ThreadLocal<Boolean> MINING = ThreadLocal.withInitial(() -> false);
    private static final Set<ServerPlayer> jumped = Collections.newSetFromMap(new WeakHashMap<>());
    private static final WeakHashMap<ServerPlayer, Double> falling = new WeakHashMap<>();

    static void register() {
        PlayerBlockBreakEvents.AFTER.register((world, player, pos, state, be) -> {
            if (!(player instanceof ServerPlayer p) || MINING.get() || p.isShiftKeyDown()) return;
            var tool = p.getMainHandItem();
            if (!tool.is(ItemTags.PICKAXES) || !tool.isCorrectToolForDrops(state)) return;
            if (level(tool, MULTISHOT) > 0) {
                var across = p.getDirection().getClockWise();
                MINING.set(true);
                try {
                    for (int sign : new int[]{-1, 1}) {
                        if (p.getMainHandItem() != tool || tool.isEmpty()) return;
                        var side = pos.relative(across, sign);
                        if (world.getBlockState(side).getDestroySpeed(world, side) <= state.getDestroySpeed(world, pos) * 2
                                && mine(p, side, true))
                            p.level().sendParticles(ParticleTypes.CRIT, side.getX()+.5, side.getY()+.5, side.getZ()+.5, 6, .2,.2,.2,.04);
                    }
                } finally { MINING.remove(); }
            }
            if (level(tool, FROST_WALKER) > 0) {
                for (var dir : Direction.values()) {
                    var near = pos.relative(dir);
                    var lava = world.getBlockState(near);
                    if (lava.is(Blocks.LAVA) && lava.getFluidState().isSource() && p.mayInteract(p.level(), near)
                            && PlayerBlockBreakEvents.BEFORE.invoker().beforeBlockBreak(world, p, near, lava, null))
                        world.setBlockAndUpdate(near, Blocks.OBSIDIAN.defaultBlockState());
                }
            }
        });
        AttackEntityCallback.EVENT.register((player, world, hand, target, hit) -> {
            if (hand != InteractionHand.MAIN_HAND || !player.isShiftKeyDown() || player.isSpectator()
                    || !(target instanceof Animal animal) || animal.isBaby() || animal.isLeashed()
                    || animal.hasCustomName() || animal.isVehicle() || animal.isPassenger()
                    || animal.getHealth() > animal.getMaxHealth() * .3f
                    || !(animal.getType() == EntityType.CHICKEN || animal.getType() == EntityType.PIG
                        || animal.getType() == EntityType.COW) || !player.getMainHandItem().is(ItemTags.SWORDS)
                    || level(player.getMainHandItem(), SILK_TOUCH) == 0) return InteractionResult.PASS;
            if (player instanceof ServerPlayer p && Combat.canHit(p, animal) && p.hasLineOfSight(animal)
                    && p.distanceToSqr(animal) <= 16 && p.mayInteract(p.level(), animal.blockPosition())) {
                var egg = SpawnEggItem.byId(animal.getType());
                if (egg != null && p.getInventory().getFreeSlot() >= 0 && p.addItem(new ItemStack(egg))) animal.discard();
            }
            return InteractionResult.SUCCESS;
        });
    }

    static java.util.List<BlockPos> plane(BlockPos center, Direction face) {
        var result = new java.util.ArrayList<BlockPos>();
        result.add(center);
        var x = face.getAxis().isVertical() ? Direction.EAST : face.getClockWise();
        var y = face.getAxis().isVertical() ? Direction.SOUTH : Direction.UP;
        for (int i = -1; i <= 1; i++) for (int j = -1; j <= 1; j++)
            if (i != 0 || j != 0) result.add(center.relative(x, i).relative(y, j));
        return result;
    }

    static boolean remote(ServerPlayer p, int rank, boolean wide) {
        var world = p.level();
        var tool = p.getMainHandItem();
        var start = p.getEyePosition();
        int range = wide ? 4 + rank : 7 + 3 * rank;
        var end = start.add(p.getLookAngle().scale(range));
        var hit = world.clip(new ClipContext(start, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, p));
        if (hit.getType() != net.minecraft.world.phys.HitResult.Type.BLOCK) {
            p.displayClientMessage(Component.literal("Mire em um bloco a até " + range + " blocos."), true);
            return false;
        }
        var center = hit.getBlockPos();
        var pos = hit.getLocation();
        int count = 0;
        MINING.set(true);
        try {
            for (var block : wide ? plane(center, hit.getDirection()) : java.util.List.of(center)) {
                if (p.getMainHandItem() != tool || tool.isEmpty()) break;
                if (mine(p, block, wide)) count++;
                else if (block.equals(center)) break;
            }
        } finally { MINING.remove(); }
        if (count == 0) {
            p.displayClientMessage(Component.literal("Bloco protegido ou ferramenta inadequada."), true);
            return false;
        }
        if (wide) {
            world.sendParticles(ParticleTypes.GUST_EMITTER_SMALL, pos.x,pos.y,pos.z, 1,0,0,0,0);
            world.sendParticles(ParticleTypes.CLOUD, pos.x,pos.y,pos.z, 36,.65,.65,.65,.14);
            p.playSound(SoundEvents.BREEZE_WIND_CHARGE_BURST.value(), .9f, 1);
        } else {
            for (int i = 1; i <= 20; i++) {
                var spot = start.lerp(pos, i / 20.0);
                world.sendParticles(ParticleTypes.END_ROD, spot.x, spot.y, spot.z, 1, 0, 0, 0, .01);
            }
            p.playSound(SoundEvents.TRIDENT_RETURN, .8f, 1.2f);
        }
        return true;
    }

    private static boolean mine(ServerPlayer p, BlockPos pos, boolean stoneOnly) {
        var world = p.level();
        var state = world.getBlockState(pos);
        if (p.isSpectator() || state.isAir() || state.hasBlockEntity()
                || (stoneOnly && !state.is(BlockTags.MINEABLE_WITH_PICKAXE))
                || (!p.isCreative() && state.requiresCorrectToolForDrops() && !p.getMainHandItem().isCorrectToolForDrops(state))
                || state.getDestroySpeed(world, pos) < 0 || !p.mayInteract(world, pos)
                || !world.getWorldBorder().isWithinBounds(pos)) return false;
        // Só traz de volta os drops novos da quebra autorizada.
        var area = new AABB(pos).inflate(.3);
        var old = stoneOnly ? java.util.List.<ItemEntity>of() : world.getEntitiesOfClass(ItemEntity.class, area);
        if (!p.gameMode.destroyBlock(pos)) return false;
        if (!stoneOnly) for (var drop : world.getEntitiesOfClass(ItemEntity.class, area)) {
            if (old.contains(drop)) continue;
            drop.setPos(p.position());
            drop.setNoPickUpDelay();
        }
        return true;
    }

    static int jump(ServerPlayer p) {
        if (p.onGround() || p.isPassenger() || p.isFallFlying() || p.getAbilities().flying || p.isSpectator()
                || !p.isAlive() || level(p.getItemBySlot(EquipmentSlot.FEET), MULTISHOT) == 0 || !jumped.add(p)) return 0;
        p.setDeltaMovement(p.getDeltaMovement().horizontal().add(p.getLookAngle().horizontal().scale(.14)).add(0, .58, 0));
        p.hurtMarked = true;
        p.resetFallDistance();
        falling.remove(p);
        p.playSound(SoundEvents.BREEZE_JUMP, .8f, 1.35f);
        ring(p, .72, 14);
        return 1;
    }

    static void tick(ServerPlayer p) {
        if (p.isAutoSpinAttack()) {
            p.level().sendParticles(ParticleTypes.SPLASH, p.getX(), p.getY()+.65, p.getZ(), 9,.4,.4,.4,.08);
            p.level().sendParticles(ParticleTypes.SMALL_GUST, p.getX(), p.getY()+.6, p.getZ(), 1,.1,.1,.1,0);
        }
        if (p.onGround()) jumped.remove(p);
        int rank = level(p.getItemBySlot(EquipmentSlot.FEET), DENSITY);
        if (rank == 0 || p.isSpectator() || !p.isAlive() || p.isFallFlying() || p.isInWater()
                || p.isPassenger() || p.getAbilities().flying || p.onClimbable()) {
            falling.remove(p);
        } else if (!p.onGround()) falling.merge(p, p.getY() + p.fallDistance, Math::max);
        else {
            var peak = falling.remove(p);
            double height = peak == null ? 0 : peak - p.getY();
            if (height >= 2 && height < 512) {
                double power = Math.min(1, height * rank / 20);
                pulse(p, (float) Math.min(10, rank * height * .6), .4 + .45 * power);
                p.playSound(power >= .6 ? SoundEvents.MACE_SMASH_GROUND_HEAVY : SoundEvents.MACE_SMASH_GROUND,
                        1, (float)(1.1 - .35 * power));
                ring(p, 1.3 + 1.7 * power, 32);
                p.level().sendParticles(ParticleTypes.CRIT, p.getX(),p.getY()+.2,p.getZ(),28,.65,.1,.65,.25);
            }
        }
    }

    private static void ring(ServerPlayer p, double radius, int steps) {
        for (int i = 0; i < steps; i++) {
            double angle = 2 * Math.PI * i / steps;
            double x = Math.cos(angle), z = Math.sin(angle);
            p.level().sendParticles(ParticleTypes.CLOUD, p.getX()+x*radius,p.getY()+.1,p.getZ()+z*radius,
                    0,x,.18,z,.09);
        }
    }

    static void pulse(ServerPlayer p, float damage, double push) {
        for (var other : p.level().getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(3, 1.5, 3),
                e -> Combat.canHit(p, e) && p.hasLineOfSight(e))) {
            if (damage > 0) other.hurtServer(p.level(), p.damageSources().mobAttack(p), damage);
            other.knockback(push, p.getX() - other.getX(), p.getZ() - other.getZ());
            other.hurtMarked = true;
        }
        p.level().sendParticles(ParticleTypes.GUST, p.getX(), p.getY() + .4, p.getZ(), 5, 1, .2, 1, 0);
    }

}
