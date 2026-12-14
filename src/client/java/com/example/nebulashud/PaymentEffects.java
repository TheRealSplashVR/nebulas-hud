package com.example.nebulashud;

import com.example.nebulashud.NebulasHudClient.Fill;
import com.example.nebulashud.NebulasHudClient.Txt;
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

import static com.example.nebulashud.NebulasHudClient.LUT;
import static com.example.nebulashud.NebulasHudClient.col;
import static com.example.nebulashud.NebulasHudClient.disk;
import static com.example.nebulashud.NebulasHudClient.rnd;
import static com.example.nebulashud.NebulasHudClient.star;

/** Stream-ready screen alerts when you receive money. Cosmetic and client-side only. */
public class PaymentEffects {
	/** Turn off to mute all payment sounds. */
	private static final boolean SOUNDS = true;

	private static final Pattern PAID = Pattern.compile(
		"(\\S+)\\s+paid you \\$?\\s*([0-9][0-9,]*\\.?[0-9]*)\\s*([kmbt])?(?![a-zA-Z])",
		Pattern.CASE_INSENSITIVE);

	// tiers: 0 toast, 1 coins, 2 gold, 3 black hole, 4 explosion, 5 jackpot
	private static final double[] TIER_MIN = {0, 100_000, 1_000_000, 5_000_000, 10_000_000, 50_000_000};
	private static final long[] TIER_MS = {5000, 5500, 6500, 7500, 8000, 9500};
	private static final int[] TIER_RGB = {0x55FF88, 0x66DDFF, 0xFFD84A, 0xB47CFF, 0xFF7A1A, 0xFF4DDE};
	private static final String[] TIER_LABEL =
		{"PAYMENT RECEIVED", "NICE PAYMENT!", "BIG PAYMENT!", "HUGE PAYMENT!", "BOOM! MEGA PAYMENT", "JACKPOT!!!"};
	private static final double[] TEST_AMOUNTS = {50_000, 250_000, 2_500_000, 5_000_000, 12_000_000, 60_000_000};

	// session totals shown on the HUD
	static double totalReceived = 0;
	static double lastAmount = 0;
	static String lastName = "";

	private record Effect(long start, double amount, String name, int seed, int tier) {}

	private static final List<Effect> active = new ArrayList<>();
	private static KeyMapping testKey;
	private static int testIndex = 0;

	public static void init(KeyMapping.Category category) {
		testKey = KeyMappingHelper.registerKeyMapping(
			new KeyMapping("key.nebulashud.test", InputConstants.KEY_K, category));

		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			while (testKey.consumeClick()) {
				trigger(TEST_AMOUNTS[testIndex % TEST_AMOUNTS.length], "Nebula_Test", false);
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
				active.removeIf(e -> now - e.start() > TIER_MS[e.tier()]);

				Fill f = (x1, y1, x2, y2, c) -> g.fill(x1, y1, x2, y2, c);
				Txt t = (s, tx, ty, c) -> g.text(mc.font, s, tx, ty, c, true);

				for (Effect e : active) drawScreenFx(f, w, h, e, now - e.start());
				int slot = 0;
				for (Effect e : active) drawCard(f, t, mc, w, h, e, now - e.start(), slot++);
			});
	}

	static void resetTotals() {
		totalReceived = 0;
		lastAmount = 0;
		lastName = "";
	}

	// ====================== MESSAGE PARSING ======================
	private static void onMessage(String text) {
		Matcher m = PAID.matcher(text);
		if (!m.find()) return;
		double amount;
		try {
			amount = Double.parseDouble(m.group(2).replace(",", ""));
		} catch (NumberFormatException ex) {
			return;
		}
		String suf = m.group(3);
		if (suf != null) {
			switch (suf.toLowerCase()) {
				case "k" -> amount *= 1e3;
				case "m" -> amount *= 1e6;
				case "b" -> amount *= 1e9;
				case "t" -> amount *= 1e12;
				default -> { }
			}
		}
		String name = m.group(1).replaceAll("^[^A-Za-z0-9_]+|[^A-Za-z0-9_]+$", "");
		if (name.isEmpty()) name = "Someone";
		trigger(amount, name, true);
	}

	private static int tierOf(double amount) {
		for (int i = TIER_MIN.length - 1; i >= 0; i--) if (amount >= TIER_MIN[i]) return i;
		return 0;
	}

	private static void trigger(double amount, String name, boolean counted) {
		int tier = tierOf(amount);
		if (active.size() >= 6) active.remove(0);
		active.add(new Effect(System.currentTimeMillis(), amount, name, (int) (System.nanoTime() & 0x7FFF), tier));
		if (counted) {
			totalReceived += amount;
			lastAmount = amount;
			lastName = name.length() > 12 ? name.substring(0, 12) : name;
		}
		playSounds(tier);
	}

	private static void playSounds(int tier) {
		if (!SOUNDS) return;
		var sm = Minecraft.getInstance().getSoundManager();
		if (tier >= 2) {
			sm.play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_PLING, 1.5f));
			sm.play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_PLING, 2.0f));
		}
		if (tier >= 4) {
			sm.play(SimpleSoundInstance.forUI(SoundEvents.GENERIC_EXPLODE, 0.8f));
			sm.play(SimpleSoundInstance.forUI(SoundEvents.GENERIC_EXPLODE, 0.6f));
		}
		if (tier >= 5) {
			sm.play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_PLING, 0.8f));
			sm.play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_PLING, 1.0f));
			sm.play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_PLING, 1.26f));
			sm.play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_PLING, 1.5f));
			sm.play(SimpleSoundInstance.forUI(SoundEvents.PLAYER_LEVELUP, 1.0f));
		}
	}

	// ====================== FULL-SCREEN EFFECTS ======================
	private static void drawScreenFx(Fill f, int w, int h, Effect e, long age) {
		int cx = w / 2, cy = h / 2 - 10;
		long dur = TIER_MS[e.tier()];
		int tier = e.tier();

		if (tier >= 3) blackHole(f, w, h, age, dur, e.seed());
		if (tier >= 5) rays(f, w, h, cx, cy, age);
		if (tier == 1) coins(f, w, h, age, e.seed(), 30, 1200);
		if (tier == 2) { goldBurst(f, cx, cy, age, e.seed()); coins(f, w, h, age, e.seed(), 45, 1800); }
		if (tier == 3) coins(f, w, h, age, e.seed(), 25, 2500);
		if (tier >= 4) coins(f, w, h, age, e.seed(), 40, 2500);
		if (tier >= 5) confetti(f, w, h, age, e.seed(), 90);
		if (tier >= 4) explosion(f, w, h, cx, cy, age, e.seed());
	}

	private static void coins(Fill f, int w, int h, long age, int seed, int count, int spread) {
		for (int i = 0; i < count; i++) {
			long delay = (long) (rnd(seed, i) * spread);
			long fd = 1500 + (long) (rnd(seed, i + 50) * 900);
			long tt = age - delay;
			if (tt < 0 || tt > fd) continue;
			double q = tt / (double) fd;
			int x = (int) (rnd(seed, i + 99) * w + Math.sin(tt / 220.0 + i) * 8);
			int y = (int) (-12 + q * (h + 24));
			int size = 5 + (i % 3);
			int sw = Math.max(1, (int) (size * Math.abs(Math.cos(tt / 130.0 + i))));
			double al = q > 0.85 ? (1 - q) / 0.15 : 1;
			int x1 = x - sw / 2;
			f.fill(x1, y, x1 + sw, y + size, col(al, 0xB8860B));
			if (sw > 2) f.fill(x1 + 1, y + 1, x1 + sw - 1, y + size - 1, col(al, 0xFFD84A));
			f.fill(x1, y, x1 + sw, y + 1, col(al, 0xFFF2A0));
		}
	}

	private static void confetti(Fill f, int w, int h, long age, int seed, int count) {
		for (int i = 0; i < count; i++) {
			long delay = (long) (rnd(seed, i + 700) * 4500);
			long fd = 2200 + (long) (rnd(seed, i + 750) * 1500);
			long tt = age - delay;
			if (tt < 0 || tt > fd) continue;
			double q = tt / (double) fd;
			int x = (int) (rnd(seed, i + 799) * w + Math.sin(tt / 260.0 + i) * 14);
			int y = (int) (-10 + q * (h + 20));
			int cw = 2 + (int) (2 * Math.abs(Math.sin(tt / 150.0 + i)));
			double al = q > 0.85 ? (1 - q) / 0.15 : 1;
			f.fill(x, y, x + cw, y + 5, col(al, LUT[(i * 23) & 255]));
		}
	}

	private static void shockwave(Fill f, int cx, int cy, long age, long delay, long life, int maxR, int rgb) {
		long t = age - delay;
		if (t < 0 || t > life) return;
		double q = t / (double) life;
		double r = maxR * (1 - Math.pow(1 - q, 3));
		double al = (1 - q) * 0.9;
		int n = 72;
		for (int i = 0; i < n; i++) {
			double ang = i * Math.PI * 2 / n;
			int x = cx + (int) (Math.cos(ang) * r);
			int y = cy + (int) (Math.sin(ang) * r * 0.85);
			f.fill(x - 1, y - 1, x + 2, y + 2, col(al, rgb));
		}
	}

	private static void goldBurst(Fill f, int cx, int cy, long age, int seed) {
		shockwave(f, cx, cy, age, 0, 1400, 170, 0xFFD84A);
		shockwave(f, cx, cy, age, 250, 1400, 170, 0xFFF2A0);
		if (age > 2400) return;
		double tt = age / 1000.0;
		double al = Math.max(0, 1 - age / 2400.0);
		for (int i = 0; i < 28; i++) {
			double ang = rnd(seed, i + 300) * Math.PI * 2;
			double sp = 60 + rnd(seed, i + 350) * 140;
			star(f, cx + (int) (Math.cos(ang) * sp * tt), cy + (int) (Math.sin(ang) * sp * tt),
				1 + (i % 2), col(al, 0xFFE680));
		}
	}

	private static void blackHole(Fill f, int w, int h, long age, long dur, int seed) {
		double k = Math.max(0, Math.min(1, Math.min(age / 800.0, (dur - age) / 1000.0)));
		if (k <= 0) return;
		double t = age / 1000.0;
		int cx = w / 2, cy = h / 2 - 10;
		f.fill(0, 0, w, h, col(0.45 * k, 0x00000A));
		int R = (int) (40 * k);
		if (R < 2) return;

		for (int i = 0; i < 48; i++) {                                   // stars spiralling in
			double a0 = rnd(seed, i) * Math.PI * 2;
			double r0 = 50 + rnd(seed, i + 100) * Math.max(w, h) * 0.42;
			double per = 2.2 + rnd(seed, i + 200) * 1.8;
			double q = ((t / per) + rnd(seed, i + 300)) % 1.0;
			double r = r0 * Math.pow(1 - q, 1.6);
			double ang = a0 + q * 5.0;
			int x = cx + (int) (Math.cos(ang) * r * 1.3);
			int y = cy + (int) (Math.sin(ang) * r * 0.75);
			double al = k * Math.min(1, r / 40.0) * Math.min(1, q * 6);
			int c = (i % 3 == 0) ? 0xFFC070 : (i % 3 == 1) ? 0xC8B4FF : 0xFFFFFF;
			f.fill(x, y, x + 2, y + 2, col(al, c));
		}

		ring(f, cx, cy, R, t, k, false);
		disk(f, cx, cy, R + 3, col(0.8 * k, 0xAA5AFF));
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
			f.fill(px, py, px + 3, py + 3, col(0.9 * k, (r << 16) | (g2 << 8) | b));
		}
	}

	private static void explosion(Fill f, int w, int h, int cx, int cy, long age, int seed) {
		if (age < 260) f.fill(0, 0, w, h, col(0.9 * (1 - age / 260.0), 0xFFFFFF));      // white flash
		if (age < 1100) f.fill(0, 0, w, h, col(0.22 * (1 - age / 1100.0), 0xFF2A00));   // red tint
		if (age < 1500) {                                                                // fireball
			double q = age / 1500.0;
			double e = 1 - (1 - q) * (1 - q);
			int R = (int) (80 * e);
			double fd = 1 - q;
			disk(f, cx, cy, R, col(0.55 * fd, 0xFF5A00), 2);
			disk(f, cx, cy, (int) (R * 0.7), col(0.7 * fd, 0xFFAA1A), 2);
			disk(f, cx, cy, (int) (R * 0.38), col(0.9 * fd, 0xFFF2B0), 2);
		}
		int maxR = (int) (Math.max(w, h) * 0.7);
		shockwave(f, cx, cy, age, 0, 1500, maxR, 0xFFD9A0);
		shockwave(f, cx, cy, age, 180, 1500, maxR, 0xFF8A3A);
		if (age < 1800) {                                                                // flying debris
			double tt = age / 1000.0;
			double al = 1 - age / 1800.0;
			for (int i = 0; i < 60; i++) {
				double ang = rnd(seed, i + 400) * Math.PI * 2;
				double sp = 140 + rnd(seed, i + 450) * 320;
				int x = cx + (int) (Math.cos(ang) * sp * tt);
				int y = cy + (int) (Math.sin(ang) * sp * tt + 260 * tt * tt);
				f.fill(x, y, x + 2, y + 2, col(al, i % 2 == 0 ? 0xFFB030 : 0xFF6A1A));
			}
		}
	}

	private static void rays(Fill f, int w, int h, int cx, int cy, long age) {
		if (age > 5000) return;
		double fade = Math.min(1, Math.min(age / 500.0, (5000 - age) / 1000.0));
		double maxR = Math.max(w, h) * 0.6;
		for (int j = 0; j < 10; j++) {
			double ang = j * Math.PI * 2 / 10 + age / 2200.0;
			double cs = Math.cos(ang), sn = Math.sin(ang);
			for (double d = 40; d < maxR; d += 26) {
				int x = cx + (int) (cs * d), y = cy + (int) (sn * d);
				double al = fade * 0.8 * (1 - d / maxR);
				f.fill(x - 1, y - 1, x + 2, y + 2, col(al, LUT[(j * 26 + (int) (d / 6) + (int) (age / 10)) & 255]));
			}
		}
	}

	// ====================== ALERT CARD ======================
	private static void drawCard(Fill f, Txt t, Minecraft mc, int w, int h, Effect e, long age, int slot) {
		long dur = TIER_MS[e.tier()];
		double fade = Math.max(0, Math.min(1, Math.min(age / 350.0, (dur - age) / 700.0)));
		if (fade <= 0.02) return;
		double ease = Math.min(1, age / 350.0);
		int rgb = TIER_RGB[e.tier()];
		String label = TIER_LABEL[e.tier()];
		String l2 = e.name() + " paid you";
		String amt = fmt(e.amount());
		String exact = "(" + String.format("%,.0f", e.amount()) + ")";
		var font = mc.font;
		int wa = font.width(amt) + 1;
		int content = Math.max(font.width(label), Math.max(font.width(l2), wa + 8 + font.width(exact)));
		int bw = content + 58, bh = 46;
		int bx = (w - bw) / 2;
		int by = h - 120 - slot * 52 + (int) ((1 - ease) * 18);
		long nowMs = System.currentTimeMillis();
		int base = (int) ((nowMs / 15) & 255);

		f.fill(bx + 2, by + 3, bx + bw + 2, by + bh + 3, col(fade * 0.4, 0x000000));
		f.fill(bx, by, bx + bw, by + bh, col(fade * 0.85, 0x0A0714));
		f.fill(bx + 2, by + 2, bx + bw - 2, by + bh / 2, col(fade * 0.14, rgb));

		int seg = 16, ssw = bw / seg;
		double sweep = ((nowMs / 8.0) % (bw + 80)) - 40;
		for (int i = 0; i < seg; i++) {
			int x1 = bx + i * ssw, x2 = (i == seg - 1) ? bx + bw : x1 + ssw;
			double mid = i * ssw + ssw / 2.0;
			int c1 = (e.tier() == 5) ? LUT[(base + i * 16) & 255] : (Math.abs(mid - sweep) < 26 ? 0xFFFFFF : rgb);
			int c2 = (e.tier() == 5) ? LUT[(base + 128 + i * 16) & 255] : rgb;
			f.fill(x1, by, x2, by + 2, col(fade, c1));
			f.fill(x1, by + bh - 2, x2, by + bh, col(fade, c2));
		}
		f.fill(bx, by, bx + 2, by + bh, col(fade, rgb));
		f.fill(bx + bw - 2, by, bx + bw, by + bh, col(fade, rgb));

		int ccx = bx + 26, ccy = by + bh / 2;                                 // coin icon
		int pr = 11 + (int) Math.round(Math.sin(age / 180.0));
		disk(f, ccx, ccy, pr + 1, col(fade, 0xB8860B));
		disk(f, ccx, ccy, pr, col(fade, 0xFFD84A));
		disk(f, ccx, ccy, pr - 3, col(fade, 0xE0A800));
		t.text("$", ccx - 2, ccy - 4, col(fade, 0xFFF2A0));

		if (fade < 0.06) return;
		int tx = bx + 48;
		if (e.tier() == 5) {
			int cx2 = tx;
			for (int i = 0; i < label.length(); i++) {
				String ch = String.valueOf(label.charAt(i));
				t.text(ch, cx2, by + 6, col(fade, LUT[(base + i * 12) & 255]));
				cx2 += font.width(ch);
			}
		} else {
			t.text(label, tx, by + 6, col(fade, rgb));
		}
		t.text(l2, tx, by + 18, col(fade, 0xE4DBFF));
		t.text(amt, tx, by + 30, col(fade, 0xFFE070));                        // double-strike = bold
		t.text(amt, tx + 1, by + 30, col(fade, 0xFFE070));
		t.text(exact, tx + wa + 8, by + 30, col(fade * 0.8, 0xB5A6E8));
	}

	static String fmt(double a) {
		String[] suf = {"", "K", "M", "B", "T"};
		int i = 0;
		double v = a;
		while (v >= 1000 && i < 4) { v /= 1000; i++; }
		String s = (v == Math.floor(v)) ? String.valueOf((long) v) : String.format("%.1f", v);
		return "$" + s + suf[i];
	}
}
