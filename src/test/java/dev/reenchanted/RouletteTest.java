package dev.reenchanted;

import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import net.minecraft.SharedConstants;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.registries.VanillaRegistries;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import net.minecraft.tags.EnchantmentTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import org.mockito.ArgumentCaptor;
import static org.junit.jupiter.api.Assertions.*;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class RouletteTest {
    @BeforeAll static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private ServerPlayer player(ItemStack held) {
        var player = mock(ServerPlayer.class);
        player.connection = mock(net.minecraft.server.network.ServerGamePacketListenerImpl.class);
        when(player.isAlive()).thenReturn(true);
        when(player.getMainHandItem()).thenReturn(held);
        when(player.getRandom()).thenReturn(RandomSource.create(1));
        when(player.getInventory()).thenReturn(mock(Inventory.class));
        when(player.getInventory().getFreeSlot()).thenReturn(4);
        player.containerMenu = mock(AbstractContainerMenu.class);
        return player;
    }

    @Test void titlesCycleThenStopOnTheExactReward() {
        var registry = VanillaRegistries.createLookup().lookupOrThrow(Registries.ENCHANTMENT);
        var winner = spy(registry.getOrThrow(Enchantments.MENDING));
        doReturn(false).when(winner).is(EnchantmentTags.CURSE);
        var choices = List.of(winner, registry.getOrThrow(Enchantments.LUNGE), registry.getOrThrow(Enchantments.FLAME));
        var reward = new EnchantmentRoll(new ItemStack(Items.STICK), winner, 1);
        for (int interval : new int[]{1, 2, 300}) {
            var animation = new RollAnimation(choices, reward, interval);
            var p = player(reward.item());
            int ticks = 0;
            while (!animation.tick(p)) assertTrue(++ticks < 50);
            assertEquals(Math.min(43, interval * 20 - 8), ticks);
            var packets = ArgumentCaptor.forClass(ClientboundSetTitleTextPacket.class);
            verify(p.connection, atLeast(3)).send(packets.capture());
            var frames = packets.getAllValues();
            for (int i = 1; i < frames.size(); i++) {
                assertNotEquals(frames.get(i-1).text().getString(), frames.get(i).text().getString());
            }
            assertEquals(Enchantment.getFullname(winner, 1).getString(), frames.getLast().text().getString());
            verify(p, times(1)).sendSystemMessage(any(net.minecraft.network.chat.Component.class));
        }
    }

    @Test @SuppressWarnings("unchecked")
    void sameTickGivesOneRewardPerEligiblePlayer() {
        var a = player(new ItemStack(Items.STICK, 10));
        var b = player(new ItemStack(Items.IRON_SWORD));
        var spectator = player(new ItemStack(Items.BOOK));
        when(spectator.isSpectator()).thenReturn(true);
        var blocked = player(new ItemStack(Items.APPLE, 2));
        var changed = player(new ItemStack(Items.STICK));
        var dropped = player(new ItemStack(Items.STICK));
        var gone = player(new ItemStack(Items.STICK));
        var full = player(new ItemStack(Items.STICK, 3));
        when(blocked.getInventory().getFreeSlot()).thenReturn(-1);

        var server = mock(MinecraftServer.class);
        var players = mock(PlayerList.class);
        when(server.getPlayerList()).thenReturn(players);
        when(players.getPlayers()).thenReturn(List.of(a, spectator, blocked, b, changed, dropped, gone, full));
        when(server.getPlayerCount()).thenReturn(4);
        var registryAccess = mock(RegistryAccess.Frozen.class);
        when(server.registryAccess()).thenReturn(registryAccess);
        Registry<Enchantment> registry = mock(Registry.class);
        when(registryAccess.lookupOrThrow(Registries.ENCHANTMENT)).thenReturn(registry);
        // O bootstrap de testes não lê as tags dos datapacks de um mundo.
        var vanilla = VanillaRegistries.createLookup().lookupOrThrow(Registries.ENCHANTMENT);
        var mending = spy(vanilla.getOrThrow(Enchantments.MENDING));
        var curse = spy(vanilla.getOrThrow(Enchantments.VANISHING_CURSE));
        doReturn(false).when(mending).is(EnchantmentTags.CURSE);
        doReturn(true).when(curse).is(EnchantmentTags.CURSE);
        when(registry.listElements()).thenAnswer(i -> Stream.of(curse, mending));

        var roulette = new Roulette(server, Path.of("unused.json"), new RouletteConfig(1, true, false));
        for (int i = 0; i < 19; i++) roulette.tick();
        verify(a, never()).setItemInHand(any(), any());
        verify(b, never()).setItemInHand(any(), any());
        roulette.tick();
        when(changed.getInventory().getSelectedSlot()).thenReturn(2);
        when(dropped.getMainHandItem()).thenReturn(ItemStack.EMPTY);
        roulette.leave(gone);
        when(full.getInventory().getFreeSlot()).thenReturn(-1);
        b.getMainHandItem().setDamageValue(23);
        assertEquals(10, a.getMainHandItem().getCount());
        assertFalse(a.getMainHandItem().isEnchanted());
        for (int i = 0; i < 11; i++) roulette.tick();
        verify(a, never()).setItemInHand(any(), any());
        verify(a.getInventory(), never()).setItem(anyInt(), any());
        roulette.tick();
        verify(a).setItemInHand(eq(InteractionHand.MAIN_HAND), argThat(item ->
                item.is(Items.STICK) && item.getEnchantments().getLevel(mending) == 1 && item.getCount() == 1));
        verify(a.getInventory()).setItem(eq(4), argThat(item ->
                item.is(Items.STICK) && !item.isEnchanted() && item.getCount() == 9));
        verify(b).setItemInHand(eq(InteractionHand.MAIN_HAND), argThat(item ->
                item.is(Items.IRON_SWORD) && item.isEnchanted() && item.getDamageValue() == 23));
        for (var cancelled : List.of(changed, dropped, gone, full)) {
            verify(cancelled, never()).setItemInHand(any(), any());
            verify(cancelled.getInventory(), never()).setItem(anyInt(), any());
        }
        verify(spectator, never()).setItemInHand(any(), any());
        verify(blocked, never()).setItemInHand(any(), any());
        verify(blocked.getInventory(), never()).setItem(anyInt(), any());
    }
}
