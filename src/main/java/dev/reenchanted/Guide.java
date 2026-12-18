package dev.reenchanted;

import java.util.function.Consumer;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.core.component.DataComponents;

final class Guide {
    static void describe(ItemStack item, Consumer<Component> out) {
        if (!item.isEnchanted()) {
            out.accept(Component.literal("Sem encantamentos ativos na mão."));
            return;
        }
        boolean pick = item.is(ItemTags.PICKAXES);
        boolean boots = item.is(ItemTags.FOOT_ARMOR);
        boolean shield = item.is(Items.SHIELD);
        for (var e : item.getEnchantments().entrySet()) {
            int n = e.getIntValue();
            String hint = switch (e.getKey().getRegisteredName()) {
                case "minecraft:lunge" -> item.is(ItemTags.SPEARS) ? "Impulso da lança" :
                        boots ? "Dois toques na mesma direção • dash" : shield ? "Investida com repulsão" : "Avanço • " + (36 - 4*n)/20f + " s";
                case "minecraft:loyalty" -> pick ? "Botão direito • traz drops de até " + (7+3*n) + " blocos" : item.is(Items.TRIDENT) ? "Retorno do tridente" : "Arremesso • " + (5 + 2*n) + " blocos";
                case "minecraft:riptide" -> item.is(ItemTags.SWORDS) ? "Giro do tridente • mesmo no seco" : "Impulso pela mira";
                case "minecraft:multishot" -> pick ? "Minera em linha de 3 • Shift desliga" : boots ? "Salto aéreo reforçado" : "Até dois alvos extras";
                case "minecraft:wind_burst" -> pick ? "Botão direito • rajada 3 × 3" : item.is(Items.MACE) ? "Impulso após esmagamento" : "Impulso ao acertar • 2 s";
                case "minecraft:density" -> boots ? "Impacto em área ao aterrissar" : shield ? "Resiste a empurrões" : "Dano em queda";
                case "minecraft:frost_walker" -> pick ? "Solidifica lava próxima à mineração" : "Lentidão e congelamento";
                case "minecraft:channeling" -> shield ? "Choque ao bloquear" : "Raio a céu aberto";
                case "minecraft:fortune" -> shield ? "Chance de refletir dano" : "Sorte extra";
                case "minecraft:infinity" -> item.has(DataComponents.FOOD) ? "25% de conservar alimento simples" : "Alcance ou munição";
                case "minecraft:silk_touch" -> item.is(ItemTags.SWORDS) ? "Shift + ataque • captura pequenos animais feridos" : "Alcance de blocos";
                case "minecraft:feather_falling" -> "Lança o alvo para cima";
                case "minecraft:efficiency" -> "+" + n*6 + "% de velocidade de ataque";
                case "minecraft:quick_charge" -> "+" + n*9 + "% de velocidade de ataque";
                case "minecraft:power" -> "+" + n*10 + "% de dano direto";
                case "minecraft:piercing" -> "Bônus contra armadura";
                case "minecraft:knockback" -> item.is(ItemTags.CHEST_ARMOR) ? "Onda defensiva" : "Empurrão";
                case "minecraft:lure" -> "Puxa o alvo";
                case "minecraft:punch" -> "Afasta o alvo";
                case "minecraft:flame" -> "Incendeia por 3 s";
                default -> "";
            };
            if (!hint.isBlank()) out.accept(Component.literal("§b› §7" + hint));
        }
    }
}
