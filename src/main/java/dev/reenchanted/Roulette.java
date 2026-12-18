package dev.reenchanted;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.IdentityHashMap;
import java.util.Map;
import net.minecraft.resources.Identifier;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.EnchantmentTags;
import net.minecraft.world.BossEvent;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.enchantment.Enchantment;

final class Roulette {
    private final MinecraftServer server;
    private final Path path;
    private final Countdown clock;
    private final ServerBossEvent bar = new ServerBossEvent(Component.empty(),
            BossEvent.BossBarColor.PURPLE, BossEvent.BossBarOverlay.PROGRESS);
    private RouletteConfig config;
    private final Map<ServerPlayer, Pending> spins = new IdentityHashMap<>();
    private final Map<ServerPlayer, java.util.Deque<Component>> history = new IdentityHashMap<>();
    private record Pending(net.minecraft.world.item.ItemStack original, int slot,
                           EnchantmentRoll reward, RollAnimation animation) {}

    Roulette(MinecraftServer server, Path path, RouletteConfig config) {
        this.server = server;
        this.path = path;
        this.config = config;
        this.clock = new Countdown(config.intervalSeconds());
        refresh();
    }

    void join(ServerPlayer player) { bar.addPlayer(player); }
    void leave(ServerPlayer player) { spins.remove(player); history.remove(player); bar.removePlayer(player); }
    void close() { spins.clear(); history.clear(); bar.removeAllPlayers(); }

    void tick() {
        if (!server.isPaused()) spins.entrySet().removeIf(entry -> {
            var p = entry.getKey();
            var spin = entry.getValue();
            if (!p.isAlive() || p.hasDisconnected()) return true;
            var held = p.getMainHandItem();
            if (p.isSpectator() || p.getInventory().getSelectedSlot() != spin.slot()
                    || held != spin.original() || held.isEmpty()
                    || !EnchantmentRoll.hasSpace(held, p.getInventory().getFreeSlot())) {
                p.connection.send(new net.minecraft.network.protocol.game.ClientboundClearTitlesPacket(true));
                skip(p, "Giro cancelado. Mantenha o item na mão e espaço livre para separar a pilha.");
                return true;
            }
            if (!spin.animation().tick(p)) return false;
            deliver(p, spin.reward());
            return true;
        });
        int previous = clock.seconds();
        boolean due = clock.tick(!server.isPaused() && server.getPlayerCount() > 0);
        if (due) rollAll();
        if (due || previous != clock.seconds()) refresh();
    }

    private void refresh() {
        bar.setVisible(config.showTimer() && !clock.paused());
        bar.setProgress(clock.fraction());
        bar.setColor(clock.seconds() <= 5 ? BossEvent.BossBarColor.YELLOW : BossEvent.BossBarColor.PURPLE);
        bar.setName(Component.literal("Re-Enchanted  •  " + clock.display()
                + (clock.seconds() <= 5 ? "  •  Segure um item!" : "")));
    }

    Component status() {
        return Component.literal("Re-Enchanted  •  " + (clock.paused() ? "Pausada em " : "Próxima roleta em ")
                + clock.display() + "  •  Intervalo de " + config.intervalSeconds() + " s");
    }

    void pause(boolean value) {
        clock.pause(value);
        refresh();
    }

    void changeInterval(int seconds) {
        apply(new RouletteConfig(seconds, config.showTimer(), config.includeCurses(), config.randomLevels()));
    }

    void reload() throws IOException {
        apply(RouletteConfig.load(path));
    }

    private void apply(RouletteConfig next) {
        config = next;
        clock.reset(next.intervalSeconds());
        refresh();
    }

    // Reconstrói a lista a cada rodada para respeitar /reload e as tags do mundo atual.
    private List<Holder.Reference<Enchantment>> pool() {
        return server.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).listElements()
                .filter(e -> config.includeCurses() || !e.is(EnchantmentTags.CURSE))
                .toList();
    }

    int rollAll() {
        var choices = pool();
        int successes = 0;
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (roll(player, choices, true)) successes++;
        }
        return successes;
    }

    boolean rollOne(ServerPlayer player) {
        if (spins.containsKey(player)) return skip(player, "Aguarde o resultado do giro atual.");
        return roll(player, pool(), true);
    }

    boolean applyOne(ServerPlayer player, String name, int rank) {
        var id = Identifier.tryParse(name);
        if (id == null) return skip(player, "Nome inválido.");
        var entry = server.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).get(id);
        if (entry.isEmpty()) return skip(player, "Encantamento desconhecido.");
        if (spins.containsKey(player)) return skip(player, "Aguarde o resultado do giro atual.");
        if (rank == 0) return roll(player, List.of(entry.get()), false);
        if (rank > entry.get().value().getMaxLevel()) return skip(player, "Nível acima do máximo vanilla.");
        return edit(player, entry.get(), rank);
    }

    boolean edit(ServerPlayer p, Holder.Reference<Enchantment> enchantment, int rank) {
        var item = p.getMainHandItem();
        if (item.isEmpty() || item.getCount() != 1 || spins.containsKey(p) || p.isSpectator())
            return skip(p, "Segure uma unidade fora de um giro.");
        var result = item.is(net.minecraft.world.item.Items.BOOK) && rank > 0
                ? item.transmuteCopy(net.minecraft.world.item.Items.ENCHANTED_BOOK, 1) : item.copy();
        var changes = new net.minecraft.world.item.enchantment.ItemEnchantments.Mutable(
                enchantment == null ? net.minecraft.world.item.enchantment.ItemEnchantments.EMPTY
                : net.minecraft.world.item.enchantment.EnchantmentHelper.getEnchantmentsForCrafting(result));
        if (enchantment != null) changes.set(enchantment, rank);
        net.minecraft.world.item.enchantment.EnchantmentHelper.setEnchantments(result, changes.toImmutable());
        if (result.is(net.minecraft.world.item.Items.ENCHANTED_BOOK) && changes.toImmutable().isEmpty())
            result = result.transmuteCopy(net.minecraft.world.item.Items.BOOK, 1);
        p.setItemInHand(InteractionHand.MAIN_HAND, result);
        p.containerMenu.broadcastChanges();
        if (p.level() != null) p.level().sendParticles(net.minecraft.core.particles.ParticleTypes.ENCHANT,
                p.getX(), p.getY() + 1, p.getZ(), 20, .35, .5, .35, .25);
        p.sendSystemMessage(Component.literal("Encantamentos atualizados."));
        return true;
    }

    int random(ServerPlayer p, int count) {
        if (spins.containsKey(p)) return 0;
        int done = 0;
        var options = pool();
        while (done < count && roll(p, options, false)) done++;
        return done;
    }

    private boolean roll(ServerPlayer player, List<Holder.Reference<Enchantment>> choices, boolean animate) {
        if (!player.isAlive() || player.isSpectator() || spins.containsKey(player)) return false;
        var held = player.getMainHandItem();
        if (held.isEmpty()) return skip(player, "Mão principal vazia. Segure um item no próximo giro.");

        int free = player.getInventory().getFreeSlot();
        if (!EnchantmentRoll.hasSpace(held, free)) {
            return skip(player, "Falta espaço para separar a pilha. Libere um slot ou segure só uma unidade.");
        }
        var result = EnchantmentRoll.draw(held, choices, player.getRandom());
        if (result.isEmpty()) return skip(player, "Nenhum encantamento disponível para este item.");
        var reward = result.get();
        if (animate && config.randomLevels()) {
            int rank = reward.level() + player.getRandom().nextInt(reward.enchantment().value().getMaxLevel() - reward.level() + 1);
            reward = new EnchantmentRoll(reward.item(), reward.enchantment(), rank);
        }

        var animation = new RollAnimation(choices, reward, config.intervalSeconds());
        if (animate) {
            spins.put(player, new Pending(held, player.getInventory().getSelectedSlot(), reward, animation));
            animation.tick(player);
        } else {
            animation.reveal(player);
            deliver(player, reward);
        }
        return true;
    }

    private void deliver(ServerPlayer p, EnchantmentRoll reward) {
        var held = p.getMainHandItem();
        var item = held.is(net.minecraft.world.item.Items.BOOK)
                ? held.transmuteCopy(net.minecraft.world.item.Items.ENCHANTED_BOOK, 1) : held.copyWithCount(1);
        var levels = new net.minecraft.world.item.enchantment.ItemEnchantments.Mutable(
                net.minecraft.world.item.enchantment.EnchantmentHelper.getEnchantmentsForCrafting(item));
        levels.upgrade(reward.enchantment(), reward.level());
        net.minecraft.world.item.enchantment.EnchantmentHelper.setEnchantments(item, levels.toImmutable());
        var rest = EnchantmentRoll.remainder(held);
        if (!rest.isEmpty()) p.getInventory().setItem(p.getInventory().getFreeSlot(), rest);
        p.setItemInHand(InteractionHand.MAIN_HAND, item);
        p.getInventory().setChanged();
        p.containerMenu.broadcastChanges();
        var log = history.computeIfAbsent(p, key -> new java.util.ArrayDeque<>());
        log.addFirst(item.getHoverName().copy().append(" • ").append(Enchantment.getFullname(reward.enchantment(), reward.level())));
        if (log.size() > 10) log.removeLast();
    }

    int history(ServerPlayer p) {
        var log = history.get(p);
        if (log == null) p.sendSystemMessage(Component.literal("Nenhum giro nesta sessão."));
        else log.forEach(p::sendSystemMessage);
        return 1;
    }

    private static boolean skip(ServerPlayer player, String reason) {
        player.sendSystemMessage(Component.literal("Re-Enchanted  •  " + reason).withStyle(ChatFormatting.YELLOW));
        return false;
    }
}
