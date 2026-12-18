package dev.reenchanted;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.enchantment.Enchantment;

/** Os quadros são apenas uma prévia. O inventário só muda após a revelação. */
final class RollAnimation {
    private static final int[] FRAMES = {0, 2, 4, 6, 8, 10, 12, 15, 18, 21, 25, 30, 36, 43};
    private final List<Component> names = new ArrayList<>();
    private final Component winner;
    private final Component message;
    private final int duration;
    private int age;
    private int index;
    private int last = -1;
    private final int excluded;

    RollAnimation(List<Holder.Reference<Enchantment>> choices, EnchantmentRoll roll, int interval) {
        for (var e : choices) names.add(e.value().description());
        excluded = choices.indexOf(roll.enchantment());
        if (names.isEmpty()) names.add(roll.enchantment().value().description());
        duration = Math.min(43, interval * 20 - 8);
        winner = Enchantment.getFullname(roll.enchantment(), roll.level());
        message = Component.literal("✦ Re-Enchanted  ").withStyle(ChatFormatting.LIGHT_PURPLE)
                .append(roll.item().getHoverName().copy().withStyle(ChatFormatting.WHITE))
                .append("  +  ").append(winner);
    }

    boolean tick(ServerPlayer player) {
        if (age >= duration) {
            reveal(player);
            return true;
        }
        if (age == 0) {
            player.connection.send(new ClientboundSetTitlesAnimationPacket(0, 12, 3));
            player.connection.send(new ClientboundSetSubtitleTextPacket(
                    Component.literal("Girando...").withStyle(ChatFormatting.GRAY)));
        }
        if (age >= FRAMES[index] * duration / 43) {
            int size = names.size();
            int previous = last;
            last = last == -1 || size < 2 ? ThreadLocalRandom.current().nextInt(size)
                    : (last + 1 + ThreadLocalRandom.current().nextInt(size - 1)) % size;
            if (size > 1 && last == excluded && age >= 36 * duration / 43) {
                last = (last + 1) % size;
                if (last == previous && size > 2) last = (last + 1) % size;
            }
            var name = names.get(last).copy().withStyle(ChatFormatting.RED, ChatFormatting.BOLD);
            player.connection.send(new ClientboundSetTitleTextPacket(name));
            sound(player, false, 0.78f + 0.065f * index);
            do { index++; } while (index < FRAMES.length - 1 && age >= FRAMES[index] * duration / 43);
        }
        age++;
        return false;
    }

    void reveal(ServerPlayer player) {
        player.connection.send(new ClientboundSetTitlesAnimationPacket(0, 26, 9));
        player.connection.send(new ClientboundSetSubtitleTextPacket(
                Component.literal("✦ Encantado! ✦").withStyle(ChatFormatting.LIGHT_PURPLE)));
        player.connection.send(new ClientboundSetTitleTextPacket(
                winner.copy().withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD)));
        sound(player, true, 1.35f);
        player.sendSystemMessage(message);
    }

    private static void sound(ServerPlayer p, boolean end, float pitch) {
        p.connection.send(new ClientboundSoundPacket(end ? SoundEvents.NOTE_BLOCK_CHIME : SoundEvents.NOTE_BLOCK_HAT,
                SoundSource.PLAYERS, p.getX(), p.getY(), p.getZ(), end ? 0.65f : 0.28f, pitch, 0L));
    }
}
