package dev.reenchanted;

import net.minecraft.core.Holder;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import static dev.reenchanted.Vanilla.level;
import static net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.*;
import static net.minecraft.world.entity.ai.attributes.Attributes.*;
import static net.minecraft.world.item.enchantment.Enchantments.*;

final class Passives {
    // O mesmo ID é isolado por atributo. Modificadores transitórios não entram no save.
    private static final Identifier MOD = Identifier.fromNamespaceAndPath("reenchanted", "held");

    static void tick(ServerPlayer p) {
        update(p, KNOCKBACK_RESISTANCE, p.isBlocking() ? .15 * level(p.getUseItem(), DENSITY) : 0, ADD_VALUE);
        var held = p.isSpectator() || !p.isAlive() ? ItemStack.EMPTY : p.getMainHandItem();
        int soul = level(held, SOUL_SPEED);
        boolean onSoul = soul > 0 && p.level().getBlockState(p.getOnPos()).is(BlockTags.SOUL_SPEED_BLOCKS);
        update(p, MOVEMENT_SPEED, onSoul ? .12 * soul : 0, ADD_MULTIPLIED_TOTAL);
        update(p, WATER_MOVEMENT_EFFICIENCY, .25 * level(held, DEPTH_STRIDER), ADD_VALUE);
        update(p, SUBMERGED_MINING_SPEED, .8 * level(held, AQUA_AFFINITY), ADD_VALUE);
        update(p, OXYGEN_BONUS, level(held, RESPIRATION), ADD_VALUE);
        update(p, SNEAKING_SPEED, .15 * level(held, SWIFT_SNEAK), ADD_VALUE);
        update(p, BURNING_TIME, -.1 * level(held, FIRE_PROTECTION), ADD_MULTIPLIED_TOTAL);
        update(p, EXPLOSION_KNOCKBACK_RESISTANCE, .1 * level(held, BLAST_PROTECTION), ADD_VALUE);
        update(p, LUCK, level(held, LUCK_OF_THE_SEA) + .5 * level(held, FORTUNE), ADD_VALUE);
        double speed = .06 * level(held, EFFICIENCY) + .09 * level(held, QUICK_CHARGE);
        update(p, ATTACK_SPEED, speed, ADD_MULTIPLIED_TOTAL);
        update(p, ARMOR, held.isDamageableItem() ? 0 : level(held, UNBREAKING), ADD_VALUE);
        update(p, BLOCK_INTERACTION_RANGE, .5 * level(held, SILK_TOUCH), ADD_VALUE);
        // Em arcos e bestas, Infinidade continua usando a mecânica vanilla de munição.
        boolean launcher = held.is(Items.BOW) || held.is(Items.CROSSBOW);
        update(p, ENTITY_INTERACTION_RANGE, launcher ? 0 : .6 * level(held, INFINITY), ADD_VALUE);
    }

    private static void update(ServerPlayer p, Holder<Attribute> attribute, double amount,
                               AttributeModifier.Operation operation) {
        var instance = p.getAttribute(attribute);
        if (instance == null) return;
        var old = instance.getModifier(MOD);
        if (old != null && old.amount() == amount) return;
        if (old != null) instance.removeModifier(MOD);
        if (amount != 0) instance.addTransientModifier(new AttributeModifier(MOD, amount, operation));
    }
}
