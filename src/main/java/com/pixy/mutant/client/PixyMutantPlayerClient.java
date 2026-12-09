package com.pixy.mutant.client;

import com.pixy.mutant.Net;
import com.pixy.mutant.PixyMutantPlayer;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.util.Identifier;
import org.lwjgl.glfw.GLFW;

public class PixyMutantPlayerClient implements ClientModInitializer {
    public static final KeyBinding.Category CATEGORY = KeyBinding.Category.create(Identifier.of(PixyMutantPlayer.MOD_ID, "main"));
    private static final String[] NAMES = {"transform", "super_jump", "ground_smash", "shockwave", "grab_throw", "roar"};
    private static final int[] DEFAULTS = {GLFW.GLFW_KEY_G, GLFW.GLFW_KEY_R, GLFW.GLFW_KEY_V, GLFW.GLFW_KEY_F, GLFW.GLFW_KEY_X, GLFW.GLFW_KEY_C};
    private static final KeyBinding[] KEYS = new KeyBinding[NAMES.length];

    @Override
    public void onInitializeClient() {
        for (int i = 0; i < KEYS.length; i++) {
            KEYS[i] = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                    "key." + PixyMutantPlayer.MOD_ID + "." + NAMES[i], InputUtil.Type.KEYSYM, DEFAULTS[i], CATEGORY));
        }

        ClientPlayNetworking.registerGlobalReceiver(Net.SyncS2C.ID, (payload, ctx) -> ClientMutantData.apply(payload));
        ClientPlayNetworking.registerGlobalReceiver(Net.CooldownS2C.ID, (payload, ctx) -> ClientMutantData.cooldown(payload));
        ClientPlayNetworking.registerGlobalReceiver(Net.ShakeS2C.ID, (payload, ctx) -> Shake.add(payload.intensity(), payload.ticks()));

        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            ClientMutantData.clientTick(mc);
            Shake.tick();
            for (int i = 0; i < KEYS.length; i++) {
                while (KEYS[i].wasPressed()) {
                    if (mc.player != null && mc.currentScreen == null) ClientPlayNetworking.send(new Net.AbilityC2S(i));
                }
            }
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, mc) -> ClientMutantData.clear());

        HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT, Identifier.of(PixyMutantPlayer.MOD_ID, "cooldowns"), PixyMutantPlayerClient::renderHud);
    }

    private static void renderHud(DrawContext ctx, net.minecraft.client.render.RenderTickCounter tc) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player == null || mc.options.hudHidden) return;
        ClientMutantData.Entry e = ClientMutantData.MAP.get(mc.player.getUuid());
        int h = mc.getWindow().getScaledHeight();
        if (e == null) {
            ctx.drawTextWithShadow(mc.textRenderer, "[" + KEYS[0].getBoundKeyLocalizedText().getString() + "] Mutant Transform", 8, h - 14, 0xFFB080E0);
            return;
        }
        ctx.drawTextWithShadow(mc.textRenderer, "MUTANT: " + e.state.name(), 8, h - 52, 0xFFB080E0);
        for (int i = 1; i < KEYS.length; i++) {
            int x = 8 + (i - 1) * 27, y = h - 40;
            int rem = ClientMutantData.CD_REMAIN[i], max = Math.max(1, ClientMutantData.CD_MAX[i]);
            ctx.fill(x, y, x + 25, y + 25, 0x90000000);
            if (rem > 0) {
                int fill = Math.round(25f * rem / max);
                ctx.fill(x, y + 25 - fill, x + 25, y + 25, 0x90A02020);
                String s = rem >= 40 ? String.valueOf((rem + 19) / 20) : String.format("%.1f", rem / 20f);
                ctx.drawTextWithShadow(mc.textRenderer, s, x + 13 - mc.textRenderer.getWidth(s) / 2, y + 9, 0xFFFFFFFF);
            } else {
                ctx.fill(x, y + 22, x + 25, y + 25, 0xFF55CC55);
            }
            String key = KEYS[i].getBoundKeyLocalizedText().getString();
            if (key.length() > 4) key = key.substring(0, 4);
            ctx.drawTextWithShadow(mc.textRenderer, key, x + 2, y + 2, 0xFFFFFF55);
        }
    }
}
