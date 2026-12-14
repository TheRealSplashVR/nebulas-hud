package com.example.nebulashud;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Screen effects when you receive money. Cosmetic and client-side only. */
public class PaymentEffects {
	private static final Pattern PAID = Pattern.compile(
		"paid you \\$?\\s*([0-9][0-9,]*\\.?[0-9]*)\\s*([kmbt])?(?![a-zA-Z])",
		Pattern.CASE_INSENSITIVE);

	private static final double EXPLOSION_MIN = 10_000_000;
	private static final double BLACK_HOLE_MIN = 5_000_000;
	private static final double GOLD_MIN = 1_000_000;
	private static final double[] TEST_AMOUNTS = {250_000, 2_500_000, 5_000_000, 25_000_000};

	private record Effect(long start, double amount) {}

	private interface Fill { void fill(int x1, int y1, int x2, int y2, int argb); }

	private static final List<Effect> active = new ArrayList<>();
	private static KeyMapping testKey;
	private static int testIndex = 0;

	public static void init(KeyMapping.Category category) {
		testKey = KeyMappingHelper.registerKeyMapping(
			new KeyMapping("key.nebulashud.test", InputConstants.KEY_K, category));

		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			while (testKey.consumeClick()) {
				trigger(TEST_AMOUNTS[testIndex % TEST_AMOUNTS.length]);
				testIndex++;
			}
		});

		ClientReceiveMessageEvents.GAME.register((message, overlay) -> onMessage(message.getString()));

		HudElementRegistry.attachElementAfter(
			VanillaHudElements.CHAT,
			Identifier.fromNamespaceAndPath(NebulasHudClient.MOD_ID, "payment_effects"),
			(g, tickCounter) -> {
				if (active.isEmpty()) return;
				Minecraft mc = Minecraft.getInstance();
				int w = mc.getWindow().getGuiScaledWidth();
				int h = mc.getWindow().getGuiScaledHeight();
				long now = System.currentTimeMillis();
				active.removeIf(e -> now - e.start() > dur(e.amount()));

				Fill f = (x1, y1, x2, y2, c) -> g.fill(x1, y1, x2, y2, c);

				for (Effect e : active) {
					double age = now - e.start();
					double p = Math.min(1, age / dur(e.amount()));
					double k = Math.max(0, Math.min(Math.min(1, p / 0.15), Math.min(1, (1 - p) / 0.2)));
					int ty;
					int tr, tg, tb;
					if (e.amount() >= BLACK_HOLE_MIN) {
						blackHole(f, w, h, k, age / 1000.0);
						ty = h / 2 - 90; tr = 200; tg = 140; tb = 255;
					} else if (e.amount() >= GOLD_MIN) {
						burst(f, w / 2, h / 2, p, k);
						ty = h / 2 - 20; tr = 255; tg = 215; tb = 60;
					} else {
						ty = (int) (h / 2 - 20 - p * 30);
						tr = 80; tg = 255; tb = 120;
					}
					int ta = (int) (255 * k);
					if (ta > 8) {
						String label = (e.amount() >= GOLD_MIN ? "" : "+") + fmt(e.amount());
						g.text(mc.font, label, w / 2 - mc.font.width(label) / 2, ty, argb(ta, tr, tg, tb), true);
					}
				}
			});
	}

	private static void onMessage(String text) {
		Matcher m = PAID.matcher(text);
		if (!m.find()) return;
		double amount;
		try {
			amount = Double.parseDouble(m.group(1).replace(",", ""));
		} catch (NumberFormatException ex) {
			return;
		}
		String suf = m.group(2);
		if (suf != null) {
			switch (suf.toLowerCase()) {
				case "k" -> amount *= 1e3;
				case "m" -> amount *= 1e6;
				case "b" -> amount *= 1e9;
				case "t" -> amount *= 1e12;
				default -> { }
			}
		}
		trigger(amount);
	}

	private static void trigger(double amount) {
		active.add(new Effect(System.currentTimeMillis(), amount));
		if (amount >= EXPLOSION_MIN) playExplosion();
	}

	/** Plays the vanilla explosion sound locally (only you hear it). */
	private static void playExplosion() {
		Minecraft mc = Minecraft.getInstance();
		mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.GENERIC_EXPLODE, 0.8f));
		mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.GENERIC_EXPLODE, 0.6f));
	}

	private static long dur(double a) {
		return a >= BLACK_HOLE_MIN ? 5000 : a >= GOLD_MIN ? 3000 : 2200;
	}

	private static void blackHole(Fill f, int w, int h, double k, double t) {
		int cx = w / 2, cy = h / 2;
		f.fill(0, 0, w, h, argb((int) (110 * k), 0, 0, 10));
		int R = (int) (36 * k);
		if (R < 2) return;
		ring(f, cx, cy, R, t, k, false);
		disk(f, cx, cy, R + 2, argb((int) (200 * k), 170, 90, 255));
		disk(f, cx, cy, R, 0xFF000000);
		ring(f, cx, cy, R, t, k, true);
	}

	private static void ring(Fill f, int cx, int cy, int R, double t, double k, boolean frontOnly) {
		for (int i = 0; i < 180; i++) {
			int layer = i % 4;
			double a = (i / 4) * (Math.PI * 2 / 45) + t * (2.4 - layer * 0.3) + layer * 0.7;
			double s = Math.sin(a);
			if (frontOnly && s <= 0) continue;
			double rr = R * 1.4 + layer * 8;
			int px = cx + (int) (Math.cos(a) * rr * 2.0);
			int py = cy + (int) (s * rr * 0.5);
			float m = layer / 3f;
			int r = (int) (255 - 105 * m), g2 = (int) (150 - 90 * m), b = (int) (40 + 215 * m);
			f.fill(px, py, px + 3, py + 3, argb((int) (230 * k), r, g2, b));
		}
	}

	private static void disk(Fill f, int cx, int cy, int R, int color) {
		for (int dy = -R; dy <= R; dy++) {
			int hw = (int) Math.sqrt((double) R * R - (double) dy * dy);
			f.fill(cx - hw, cy + dy, cx + hw, cy + dy + 1, color);
		}
	}

	private static void burst(Fill f, int cx, int cy, double p, double k) {
		double rad = 20 + p * 130;
		for (int i = 0; i < 72; i++) {
			double a = i * (Math.PI * 2 / 72);
			int x = cx + (int) (Math.cos(a) * rad);
			int y = cy + (int) (Math.sin(a) * rad);
			f.fill(x, y, x + 4, y + 4, argb((int) (240 * k), 255, 200 + (i % 3) * 18, 60));
		}
	}

	private static String fmt(double a) {
		String[] suf = {"", "K", "M", "B", "T"};
		int i = 0;
		double v = a;
		while (v >= 1000 && i < 4) { v /= 1000; i++; }
		String s = (v == Math.floor(v)) ? String.valueOf((long) v) : String.format("%.1f", v);
		return "$" + s + suf[i];
	}

	private static int argb(int a, int r, int g, int b) {
		return (clamp(a) << 24) | (clamp(r) << 16) | (clamp(g) << 8) | clamp(b);
	}

	private static int clamp(int v) { return Math.max(0, Math.min(255, v)); }
}
