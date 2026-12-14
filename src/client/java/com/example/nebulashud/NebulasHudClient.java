package com.example.nebulashud;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;

/**
 * Nebulas Minecraft HUD - purely cosmetic, client-side overlay.
 * Shows only info the vanilla client already has. Sends nothing to the server.
 */
public class NebulasHudClient implements ClientModInitializer {
	public static final String MOD_ID = "nebulashud";

	/** Set to true to test the welcome banner in single-player. */
	private static final boolean ALWAYS_WELCOME = false;

	private static final String TITLE = "Nebulas Client";
	private static final String WELCOME_1 = "Welcome to Donut SMP";
	private static final String WELCOME_2 = "Thanks for using the Nebula Client! We got an huge update with a gui revamp!";
	private static final long WELCOME_MS = 6500;

	private static final String[] LABELS = {"XYZ", "Facing", "FPS", "Ping", "Session"};
	private static final int ROWS = LABELS.length;
	private static final int PAD = 7, HEADER_H = 16, ROW_H = 11;

	/** Precomputed nebula palette (purple -> blue -> pink -> cyan) so no math runs per frame. */
	private static final int[] LUT = new int[256];
	static {
		for (int i = 0; i < 256; i++) {
			double ph = i * Math.PI * 2 / 256.0;
			int r = (int) (255 * Math.max(0, Math.min(1, 0.55 + 0.45 * Math.sin(ph))));
			int g = (int) (255 * Math.max(0, Math.min(1, 0.35 + 0.30 * Math.sin(ph + 2.1))));
			int b = (int) (255 * Math.max(0, Math.min(1, 0.80 + 0.20 * Math.sin(ph + 4.2))));
			LUT[i] = (r << 16) | (g << 8) | b;
		}
	}

	private static final KeyMapping.Category CATEGORY =
		KeyMapping.Category.register(Identifier.fromNamespaceAndPath(MOD_ID, "main"));

	private static KeyMapping toggleKey;
	private static KeyMapping resetKey;
	private static boolean enabled = true;
	private static long sessionStartMs = System.currentTimeMillis();

	// cached HUD data (refreshed 4x per second instead of every frame)
	private static final String[] values = new String[ROWS];
	private static final int[] valueColors = new int[ROWS];
	private static final int[] valueW = new int[ROWS];
	private static final int[] labelW = new int[ROWS];
	private static int panelW = 124;
	private static int refreshTicks = 0;

	// cached text layout (computed once)
	private static String[] titleCh;
	private static int[] titleX;
	private static int titleW;
	private static String[] w1Ch;
	private static int[] w1X;
	private static int w1W, w2W;

	// welcome banner state
	private static boolean welcomePending = false;
	private static long welcomeStart = 0;

	@Override
	public void onInitializeClient() {
		toggleKey = KeyMappingHelper.registerKeyMapping(
			new KeyMapping("key.nebulashud.toggle", InputConstants.KEY_M, CATEGORY));
		resetKey = KeyMappingHelper.registerKeyMapping(
			new KeyMapping("key.nebulashud.reset", InputConstants.KEY_J, CATEGORY));

		PaymentEffects.init(CATEGORY);

		ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> {
			var sd = client.getCurrentServer();
			boolean donut = sd != null && sd.ip != null && sd.ip.toLowerCase().contains("donut");
			if (donut || ALWAYS_WELCOME) welcomePending = true;
		});

		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			while (toggleKey.consumeClick()) enabled = !enabled;
			while (resetKey.consumeClick()) sessionStartMs = System.currentTimeMillis();
			if (enabled && (refreshTicks++ % 5 == 0)) refresh(client);
		});

		HudElementRegistry.attachElementAfter(
			VanillaHudElements.CHAT,
			Identifier.fromNamespaceAndPath(MOD_ID, "overlay"),
			(g, tickCounter) -> {
				Minecraft mc = Minecraft.getInstance();
				if (mc.player == null) return;
				long now = System.currentTimeMillis();
				int base = (int) ((now / 15) & 255);

				// ---------- main HUD panel ----------
				if (enabled && titleCh != null && values[0] != null) {
					int x = 6, y = 6, pw = panelW;
					int h = HEADER_H + 6 + ROWS * ROW_H + 3;
					int bg = 0xC00B0618, hdr = 0xE0170B33;

					g.fill(x + 1, y + 2, x + pw + 1, y + h + 2, 0x44000000);       // soft shadow
					g.fill(x + 1, y, x + pw - 1, y + h, bg);                          // rounded body
					g.fill(x, y + 1, x + pw, y + h - 1, bg);
					g.fill(x + 1, y, x + pw - 1, y + HEADER_H, hdr);                  // header band
					g.fill(x, y + 1, x + pw, y + HEADER_H, hdr);

					int seg = 10, sw = pw / seg;                                       // animated accent line
					for (int i = 0; i < seg; i++) {
						int x1 = x + i * sw;
						int x2 = (i == seg - 1) ? x + pw : x1 + sw;
						g.fill(x1, y + HEADER_H, x2, y + HEADER_H + 2, 0xFF000000 | LUT[(base + i * 18) & 255]);
					}

					int tx = x + (pw - titleW) / 2;                                    // gradient title
					for (int i = 0; i < titleCh.length; i++) {
						g.text(mc.font, titleCh[i], tx + titleX[i], y + 4, 0xFF000000 | LUT[(base + i * 9) & 255], true);
					}

					int ry = y + HEADER_H + 6;
					for (int i = 0; i < ROWS; i++) {
						int rowY = ry + i * ROW_H;
						if ((i & 1) == 1) g.fill(x + 3, rowY - 2, x + pw - 3, rowY + ROW_H - 2, 0x22FFFFFF);
						g.text(mc.font, LABELS[i], x + PAD, rowY, 0xFFB9A8E8, true);
						g.text(mc.font, values[i], x + pw - PAD - valueW[i], rowY, valueColors[i], true);
					}
				}

				// ---------- welcome banner ----------
				if (welcomePending) {
					welcomePending = false;
					welcomeStart = now;
					playDing(mc);
				}
				if (welcomeStart > 0) {
					long age = now - welcomeStart;
					if (age > WELCOME_MS) {
						welcomeStart = 0;
					} else {
						if (w1Ch == null) layoutWelcome(mc);
						double a = Math.max(0, Math.min(1, Math.min(age / 450.0, (WELCOME_MS - age) / 900.0)));
						int A = (int) (a * 255);
						if (A > 8) {
							int sw = mc.getWindow().getGuiScaledWidth();
							int bw = Math.max(w1W, w2W) + 30, bh = 36;
							int bx = (sw - bw) / 2;
							int by = 22 - (int) ((1 - a) * 14);
							int body = ((int) (a * 0xD0) << 24) | 0x0B0618;

							g.fill(bx + 1, by + 2, bx + bw + 1, by + bh + 2, ((int) (a * 0x44)) << 24);
							g.fill(bx + 1, by, bx + bw - 1, by + bh, body);
							g.fill(bx, by + 1, bx + bw, by + bh - 1, body);

							int seg = 12, ssw = bw / seg;
							for (int i = 0; i < seg; i++) {
								int x1 = bx + i * ssw;
								int x2 = (i == seg - 1) ? bx + bw : x1 + ssw;
								g.fill(x1, by, x2, by + 2, (A << 24) | LUT[(base + i * 16) & 255]);
							}

							int tx = bx + (bw - w1W) / 2;
							for (int i = 0; i < w1Ch.length; i++) {
								g.text(mc.font, w1Ch[i], tx + w1X[i], by + 9, (A << 24) | LUT[(base + i * 11) & 255], true);
							}
							g.text(mc.font, WELCOME_2, bx + (bw - w2W) / 2, by + 22, (A << 24) | 0xE8DFFF, true);
						}
					}
				}
			});
	}

	/** Recomputes the cached HUD strings, colors and widths. Runs 4x per second. */
	private static void refresh(Minecraft mc) {
		LocalPlayer p = mc.player;
		if (p == null) return;
		var font = mc.font;

		if (titleCh == null) {
			titleCh = new String[TITLE.length()];
			titleX = new int[TITLE.length()];
			int cx = 0;
			for (int i = 0; i < TITLE.length(); i++) {
				titleCh[i] = String.valueOf(TITLE.charAt(i));
				titleX[i] = cx;
				cx += font.width(titleCh[i]);
			}
			titleW = cx;
			for (int i = 0; i < ROWS; i++) labelW[i] = font.width(LABELS[i]);
		}

		values[0] = p.getBlockX() + " " + p.getBlockY() + " " + p.getBlockZ();
		valueColors[0] = 0xFFFFFFFF;

		values[1] = p.getDirection().getName().toUpperCase() + " " + Math.round(Mth.wrapDegrees(p.getYRot())) + "\u00b0";
		valueColors[1] = 0xFFFFFFFF;

		int fps = mc.getFps();
		values[2] = String.valueOf(fps);
		valueColors[2] = fps >= 100 ? 0xFF55FF55 : fps >= 50 ? 0xFFFFFF55 : 0xFFFF5555;

		var info = mc.getConnection() != null ? mc.getConnection().getPlayerInfo(p.getUUID()) : null;
		if (info != null) {
			int ping = info.getLatency();
			values[3] = ping + "ms";
			valueColors[3] = ping < 80 ? 0xFF55FF55 : ping < 150 ? 0xFFFFFF55 : 0xFFFF5555;
		} else {
			values[3] = "--";
			valueColors[3] = 0xFFAAAAAA;
		}

		long s = (System.currentTimeMillis() - sessionStartMs) / 1000;
		values[4] = String.format("%02d:%02d:%02d", s / 3600, (s / 60) % 60, s % 60);
		valueColors[4] = 0xFFFFFFFF;

		int need = titleW + 20;
		for (int i = 0; i < ROWS; i++) {
			valueW[i] = font.width(values[i]);
			need = Math.max(need, PAD * 2 + labelW[i] + 14 + valueW[i]);
		}
		panelW = Math.max(panelW, need); // only grows, so the panel never jitters
	}

	private static void layoutWelcome(Minecraft mc) {
		var font = mc.font;
		w1Ch = new String[WELCOME_1.length()];
		w1X = new int[WELCOME_1.length()];
		int cx = 0;
		for (int i = 0; i < WELCOME_1.length(); i++) {
			w1Ch[i] = String.valueOf(WELCOME_1.charAt(i));
			w1X[i] = cx;
			cx += font.width(w1Ch[i]);
		}
		w1W = cx;
		w2W = font.width(WELCOME_2);
	}

	private static void playDing(Minecraft mc) {
		mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_PLING, 1.4f));
		mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_PLING, 1.9f));
	}
}
