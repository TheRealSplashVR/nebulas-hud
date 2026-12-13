package com.example.nebulashud;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/**
 * Nebulas Minecraft HUD - purely cosmetic, client-side overlay.
 * Shows only info the vanilla client already has. Sends nothing to the server.
 */
public class NebulasHudClient implements ClientModInitializer {
	public static final String MOD_ID = "nebulashud";
	private static final String TITLE = "Nebulas Minecraft HUD";

	private static final KeyMapping.Category CATEGORY =
		KeyMapping.Category.register(Identifier.fromNamespaceAndPath(MOD_ID, "main"));

	private static KeyMapping toggleKey;
	private static KeyMapping resetKey;
	private static boolean enabled = true;
	private static long sessionStartMs = System.currentTimeMillis();

	@Override
	public void onInitializeClient() {
		toggleKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
			"key.nebulashud.toggle", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_H, CATEGORY));
		resetKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
			"key.nebulashud.reset", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_J, CATEGORY));

		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			while (toggleKey.consumeClick()) enabled = !enabled;
			while (resetKey.consumeClick()) sessionStartMs = System.currentTimeMillis();
		});

		HudElementRegistry.attachElementAfter(
			VanillaHudElements.CHAT,
			Identifier.fromNamespaceAndPath(MOD_ID, "overlay"),
			(graphics, tickCounter) -> render(graphics));
	}

	/** Slowly shifting nebula palette: purple -> blue -> pink -> cyan. */
	private static int nebula(double phase) {
		float r = (float) (0.55 + 0.45 * Math.sin(phase));
		float g = (float) (0.35 + 0.30 * Math.sin(phase + 2.1));
		float b = (float) (0.80 + 0.20 * Math.sin(phase + 4.2));
		int ri = (int) (Mth.clamp(r, 0f, 1f) * 255);
		int gi = (int) (Mth.clamp(g, 0f, 1f) * 255);
		int bi = (int) (Mth.clamp(b, 0f, 1f) * 255);
		return 0xFF000000 | (ri << 16) | (gi << 8) | bi;
	}

	private static void render(GuiGraphics g) {
		Minecraft mc = Minecraft.getInstance();
		LocalPlayer p = mc.player;
		if (!enabled || p == null || mc.options.hideGui || mc.getDebugOverlay().showDebugScreen()) return;

		double t = System.currentTimeMillis() / 600.0;

		List<String> lines = new ArrayList<>();
		lines.add(String.format("\u00a7bXYZ \u00a7f%d %d %d", p.getBlockX(), p.getBlockY(), p.getBlockZ()));
		lines.add("\u00a7dFacing \u00a7f" + p.getDirection().getName().toUpperCase()
			+ " \u00a77(" + Math.round(Mth.wrapDegrees(p.getYRot())) + "\u00b0)");
		lines.add("\u00a79FPS \u00a7f" + mc.getFps());

		var info = mc.getConnection() != null ? mc.getConnection().getPlayerInfo(p.getUUID()) : null;
		if (info != null) lines.add("\u00a75Ping \u00a7f" + info.getLatency() + "ms");

		long s = (System.currentTimeMillis() - sessionStartMs) / 1000;
		lines.add(String.format("\u00a73Session \u00a7f%02d:%02d:%02d", s / 3600, (s / 60) % 60, s % 60));

		int x = 8, y = 8, pad = 5;
		int w = mc.font.width(TITLE);
		for (String l : lines) w = Math.max(w, mc.font.width(l));
		int h = 14 + lines.size() * 11;

		// panel + glowing nebula border
		g.fill(x - pad, y - pad, x + w + pad, y + h, 0xAA0B0620);
		int top = nebula(t), bottom = nebula(t + 2.5);
		g.fill(x - pad, y - pad, x + w + pad, y - pad + 2, top);
		g.fill(x - pad, y + h - 2, x + w + pad, y + h, bottom);
		g.fill(x - pad, y - pad, x - pad + 1, y + h, top);
		g.fill(x + w + pad - 1, y - pad, x + w + pad, y + h, bottom);

		// animated gradient title, one character at a time
		int cx = x;
		for (int i = 0; i < TITLE.length(); i++) {
			String ch = String.valueOf(TITLE.charAt(i));
			g.drawString(mc.font, ch, cx, y, nebula(t + i * 0.45), true);
			cx += mc.font.width(ch);
		}

		for (int i = 0; i < lines.size(); i++) {
			g.drawString(mc.font, lines.get(i), x, y + 14 + i * 11, 0xFFFFFFFF, true);
		}
	}
}
