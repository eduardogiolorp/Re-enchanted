package dev.reenchanted;

import java.util.List;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.registries.VanillaRegistries;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.level.*;
import net.minecraft.tags.*;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.*;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.phys.*;
import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AbilitiesTest {
    @BeforeAll static void init() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test void tapsRequireReleaseAndSameKeyWithinWindow() {
        var taps = new DoubleTap();
        assertEquals(-1, taps.sample(1, 1000));
        assertEquals(-1, taps.sample(1, 1050));
        taps.sample(0, 1080);
        assertEquals(0, taps.sample(1, 1100));
        taps.sample(0, 1150);
        assertEquals(-1, taps.sample(2, 1200));
        assertEquals(-1, taps.sample(4, 1250));
        assertEquals(-1, taps.sample(2, 1501));
        taps.sample(0, 1510);
        assertEquals(1, taps.sample(2, 1600));
    }

    @Test void bootsMoveRelativeToView() {
        assertTrue(ActiveAbilities.bootImpulse(0, 0, 1).z > 1);
        assertTrue(ActiveAbilities.bootImpulse(0, 1, 1).x < -1);
        assertTrue(ActiveAbilities.bootImpulse(0, 2, 1).z < -1);
        assertTrue(ActiveAbilities.bootImpulse(0, 3, 1).x > 1);
        assertTrue(ActiveAbilities.bootImpulse(90, 0, 1).x < -1);
    }

    @Test void bootDashNeedsEnchantedBootsAndHasSeparateCooldown() {
        var registry = VanillaRegistries.createLookup().lookupOrThrow(Registries.ENCHANTMENT);
        var boots = EnchantmentRoll.draw(new ItemStack(Items.IRON_BOOTS),
                List.of(registry.getOrThrow(Enchantments.LUNGE)), RandomSource.create(7)).orElseThrow().item();
        var p = mock(ServerPlayer.class);
        var world = mock(ServerLevel.class);
        when(p.level()).thenReturn(world);
        when(p.isAlive()).thenReturn(true);
        when(p.isCreative()).thenReturn(true);
        when(p.getItemBySlot(EquipmentSlot.FEET)).thenReturn(ItemStack.EMPTY);
        var controls = new ActiveAbilities();
        assertEquals(0, controls.bootDash(p, 3));
        when(p.getItemBySlot(EquipmentSlot.FEET)).thenReturn(boots);
        assertEquals(1, controls.bootDash(p, 3));
        assertEquals(0, controls.bootDash(p, 1));
        p.tickCount = 28;
        assertEquals(1, controls.bootDash(p, 1));
        verify(p, times(2)).setDeltaMovement(any(Vec3.class));
    }

    @Test void densityFiresOnceUponLanding() {
        var registry = VanillaRegistries.createLookup().lookupOrThrow(Registries.ENCHANTMENT);
        var boots = EnchantmentRoll.draw(new ItemStack(Items.IRON_BOOTS),
                List.of(registry.getOrThrow(Enchantments.DENSITY)), RandomSource.create(6)).orElseThrow().item();
        var p = mock(ServerPlayer.class);
        var world = mock(ServerLevel.class);
        var abilities = new net.minecraft.world.entity.player.Abilities();
        when(p.level()).thenReturn(world);
        when(p.isAlive()).thenReturn(true);
        when(p.getAbilities()).thenReturn(abilities);
        when(p.getBoundingBox()).thenReturn(new AABB(BlockPos.ZERO));
        when(p.getItemBySlot(EquipmentSlot.FEET)).thenReturn(boots);
        when(p.getY()).thenReturn(5d);
        Adaptive.tick(p);
        when(p.getY()).thenReturn(0d);
        when(p.onGround()).thenReturn(true);
        Adaptive.tick(p);
        Adaptive.tick(p);
        verify(p, times(1)).playSound(eq(net.minecraft.sounds.SoundEvents.MACE_SMASH_GROUND), anyFloat(), anyFloat());
    }

    @Test void planeMatchesAllSixFaces() {
        for (Direction face : Direction.values()) {
            var area = Adaptive.plane(BlockPos.ZERO, face);
            assertEquals(9, area.stream().distinct().count());
            assertEquals(BlockPos.ZERO, area.getFirst());
            for (var spot : area) assertEquals(0, spot.get(face.getAxis()));
        }
    }

    @Test void swordStartsNativeSpinOnDryLand() {
        var registry = VanillaRegistries.createLookup().lookupOrThrow(Registries.ENCHANTMENT);
        var sword = spy(EnchantmentRoll.draw(new ItemStack(Items.IRON_SWORD),
                List.of(registry.getOrThrow(Enchantments.RIPTIDE)), RandomSource.create(8)).orElseThrow().item());
        doReturn(false).when(sword).is(ItemTags.SPEARS);
        doReturn(false).when(sword).is(ItemTags.PICKAXES);
        doReturn(true).when(sword).is(ItemTags.SWORDS);
        var p = mock(ServerPlayer.class);
        var world = mock(ServerLevel.class);
        when(p.level()).thenReturn(world);
        when(p.isAlive()).thenReturn(true);
        when(p.isCreative()).thenReturn(true);
        when(p.getLookAngle()).thenReturn(new Vec3(0, 0, 1));
        when(p.getMainHandItem()).thenReturn(sword);
        when(p.getItemBySlot(EquipmentSlot.FEET)).thenReturn(ItemStack.EMPTY);
        var controls = new ActiveAbilities();
        assertSame(InteractionResult.SUCCESS, controls.use(p, world, InteractionHand.MAIN_HAND));
        verify(p).startAutoSpinAttack(20, 8f, sword);
        verify(p).setDeltaMovement(new Vec3(0,0,2));
    }

    @Test void miningUsesServerRulesAndReturnsOnlyNewDrops() throws Exception {
        var p = mock(ServerPlayer.class);
        var world = mock(ServerLevel.class);
        var gm = mock(ServerPlayerGameMode.class);
        var field = ServerPlayer.class.getField("gameMode");
        field.setAccessible(true);
        field.set(p, gm);
        var pos = new BlockPos(0,0,4);
        var state = mock(BlockState.class);
        var border = mock(WorldBorder.class);
        var existing = mock(ItemEntity.class);
        var fresh = mock(ItemEntity.class);
        when(p.level()).thenReturn(world);
        when(p.position()).thenReturn(Vec3.ZERO);
        when(p.getEyePosition()).thenReturn(Vec3.ZERO);
        when(p.getLookAngle()).thenReturn(new Vec3(0,0,1));
        when(p.getMainHandItem()).thenReturn(new ItemStack(Items.DIAMOND_PICKAXE));
        when(world.clip(any(ClipContext.class))).thenReturn(new BlockHitResult(new Vec3(0,0,4), Direction.NORTH, pos, false));
        when(world.getWorldBorder()).thenReturn(border);
        when(border.isWithinBounds(any(BlockPos.class))).thenReturn(true);
        when(world.getBlockState(any())).thenReturn(state);
        when(state.is(BlockTags.MINEABLE_WITH_PICKAXE)).thenReturn(true);
        when(gm.destroyBlock(any())).thenReturn(true);
        when(world.getEntitiesOfClass(eq(ItemEntity.class), any(AABB.class)))
                .thenReturn(List.of(existing)).thenReturn(List.of(existing, fresh));
        assertFalse(Adaptive.remote(p, 1, false));
        verify(gm, never()).destroyBlock(any());
        when(p.mayInteract(eq(world), any(BlockPos.class))).thenReturn(true);
        assertTrue(Adaptive.remote(p, 1, false));
        verify(gm).destroyBlock(pos);
        verify(existing, never()).setPos(any(Vec3.class));
        verify(fresh).setPos(Vec3.ZERO);
        clearInvocations(gm);
        assertTrue(Adaptive.remote(p, 1, true));
        verify(gm, times(9)).destroyBlock(any());
    }
}
