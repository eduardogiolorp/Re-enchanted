package dev.reenchanted;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.enchantment.Enchantments;
import org.lwjgl.glfw.GLFW;

public final class ClientControls implements ClientModInitializer {
    private boolean jumping;
    private boolean airborne;
    private final DoubleTap taps = new DoubleTap();
    public void onInitializeClient() {
        var cycle = KeyBindingHelper.registerKeyBinding(new KeyMapping("Re-Enchanted • Alternar habilidade",
                GLFW.GLFW_KEY_R, KeyMapping.Category.GAMEPLAY));
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            boolean down = mc.options.keyJump.isDown();
            boolean pressed = down && !jumping;
            jumping = down;
            var net = mc.getConnection();
            if (mc.screen != null || mc.player == null || net == null ||
                    net.getCommands().getRoot().getChild("reenchanted") == null) return;
            while (cycle.consumeClick()) net.sendCommand("reenchanted cycle");
            int mask = (mc.options.keyUp.isDown() ? 1 : 0) | (mc.options.keyRight.isDown() ? 2 : 0)
                    | (mc.options.keyDown.isDown() ? 4 : 0) | (mc.options.keyLeft.isDown() ? 8 : 0);
            int dir = taps.sample(mask, System.currentTimeMillis());
            if (dir >= 0 && Vanilla.level(mc.player.getItemBySlot(EquipmentSlot.FEET), Enchantments.LUNGE) > 0)
                net.sendCommand("reenchanted dash " + dir);
            if (pressed && airborne && !mc.player.onGround() && Vanilla.level(
                    mc.player.getItemBySlot(EquipmentSlot.FEET), Enchantments.MULTISHOT) > 0)
                net.sendCommand("reenchanted jump");
            airborne = !mc.player.onGround();
        });
        ItemTooltipCallback.EVENT.register((stack, ctx, type, lines) -> {
            if (!stack.isEnchanted()) return;
            var window = Minecraft.getInstance().getWindow();
            if (InputConstants.isKeyDown(window, GLFW.GLFW_KEY_LEFT_SHIFT)
                    || InputConstants.isKeyDown(window, GLFW.GLFW_KEY_RIGHT_SHIFT))
                Guide.describe(stack, lines::add);
            else lines.add(Component.literal("§8[Shift] §dRe-Enchanted"));
        });
    }
}
