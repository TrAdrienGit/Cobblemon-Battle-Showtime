package com.mystaria.showtime.battle;

import java.util.List;
import java.util.Locale;

import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;

import com.mystaria.showtime.api.BattleButton;
import com.mystaria.showtime.api.BattlePanelStyle;
import com.mystaria.showtime.api.ShowtimeHooks;
import com.mystaria.showtime.audio.BattleMusic;
import com.mystaria.showtime.audio.MusicSettings;
import com.mystaria.showtime.config.ShowtimeConfig;

/**
 * Over Cobblemon's battle screen while a battle is filmed, right side under the opponent's tile: a small music player
 * (2026-10-29: the title, which opens the list of the folder's tracks to pick one; volume − / bar / +; next
 * track), then a column of buttons — Showtime's staged / free camera, plus those other mods add
 * ({@link ShowtimeHooks#addButton}: Phantasmon's turn timer). Drawn over the screen and clicked through Fabric's
 * screen events rather than added as widgets: Cobblemon rebuilds its own widgets at every sub-screen.
 *
 * <p>Drawn in screen pixels, not GUI pixels (2026-11-30): edges one screen pixel thin and text two screen pixels per
 * font pixel, as the menus of the mods that build on Showtime draw theirs; at GUI scale 3, GUI pixels made the keys look
 * coarse and cut the track's title short. The keys stand on their own, with nothing behind them, half transparent.
 */
public final class BattleScreenButtons {

	// Sizes in fine pixels ({@link #perGui}): one screen pixel each, two above a 1080p height.
	private static final int W = 340;
	private static final int ROW = 32;
	/** The volume row. */
	private static final int VOLUME = 24;
	private static final int GAP = 6;
	private static final int NEXT_W = 36;
	/** The track list, left of the column. */
	private static final int LIST_W = 360;
	private static final int LIST_ROW = 24;
	private static final int LIST_ROWS = 12;

	// Anchors in GUI pixels: Cobblemon lays its tiles out in them.
	/** Under Cobblemon's opponent tile (inset 10, tile 40 high)... */
	private static final int TOP_COBBLEMON = 56;
	/** ...or under Cobblemon Battle Extras' taller one, with its stat stages. */
	private static final int TOP_BATTLE_EXTRAS = 68;
	private static final boolean BATTLE_EXTRAS = net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("cobblemon-battle-extras");
	private static final int TOP_ONE_TILE = (BATTLE_EXTRAS ? TOP_BATTLE_EXTRAS : TOP_COBBLEMON) + 3;
	/** Each further opponent tile (doubles, triples) is this much lower: Cobblemon's spacing, or Battle Extras' taller one. */
	private static final int TILE_STEP = BATTLE_EXTRAS ? 43 : 40;
	/** Clear of the screen edge, or of Battle Extras' column of the opponent's team down the right edge (26 wide). */
	private static final int RIGHT_INSET = BATTLE_EXTRAS ? 36 : 10;

	// Colours: Showtime's own (Cobblemon's greys), or another mod's look (ShowtimeHooks.setPanelStyle, 2026-11-25).
	private static final int SHINE = 0x30FFFFFF;
	private static final int SHADE = 0x50000000;
	private static final ResourceLocation UNIFORM = ResourceLocation.parse("uniform");
	/** The style of the frame being drawn. Render thread only. */
	private static BattlePanelStyle style = BattlePanelStyle.SHOWTIME;

	private static boolean listOpen;
	private static int listScroll;

	private BattleScreenButtons() {
	}

	private static final net.minecraft.resources.ResourceLocation EARLY =
			net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("cobblemon_battle_showtime", "early");

	public static void register() {
		ShowtimeHooks.addButton(new BattleButton(BattleButton.CAMERA_ORDER, () -> true,
				() -> Component.translatable(BattleCameraDirector.active() ? "cobblemon_battle_showtime.buttons.camera_staged"
						: "cobblemon_battle_showtime.buttons.camera_free").getString(),
				() -> BattleCameraDirector.active() ? BattleButton.GREEN : BattleButton.CYAN, () -> true, BattleCameraDirector::toggle));
		ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
			if (!"BattleGUI".equals(screen.getClass().getSimpleName())) {
				return;
			}
			// Drawn before the other mods' overlays (Battle Extras' team tooltips must cover the panel, 2026-11-08).
			var afterRender = ScreenEvents.afterRender(screen);
			afterRender.addPhaseOrdering(EARLY, net.fabricmc.fabric.api.event.Event.DEFAULT_PHASE);
			afterRender.register(EARLY, (current, graphics, mouseX, mouseY, tickDelta) -> {
				if (BattleCameraDirector.inBattle() && !BattleShowtime.playing()) {
					render(current, graphics, mouseX, mouseY);
				}
			});
			ScreenMouseEvents.allowMouseClick(screen).register((current, mouseX, mouseY, button) ->
					button != 0 || !BattleCameraDirector.inBattle() || !click(current, mouseX * perGui(), mouseY * perGui()));
			ScreenMouseEvents.allowMouseScroll(screen).register((current, mouseX, mouseY, horizontal, vertical) -> {
				if (!listOpen || !BattleCameraDirector.inBattle() || !inList(current, mouseX * perGui(), mouseY * perGui())) {
					return true;
				}
				listScroll = Mth.clamp(listScroll - (int) Math.signum(vertical), 0, Math.max(0, tracks().size() - LIST_ROWS));
				return false;
			});
		});
	}

	// =====================================================================
	// Layout (fine pixels)
	// =====================================================================

	/** Screen pixels per fine pixel. */
	private static int unit() {
		return Math.max(1, Math.round(Minecraft.getInstance().getWindow().getHeight() / 1080f));
	}

	/** Fine pixels per GUI pixel. */
	private static double perGui() {
		return Minecraft.getInstance().getWindow().getGuiScale() / unit();
	}

	private static int x(Screen screen) {
		return (int) Math.round((screen.width - RIGHT_INSET) * perGui()) - W;
	}

	/**
	 * Top of the panel: under the opponent's last tile, so the panel never hides the second Pokémon's tile in a
	 * doubles battle (2026-11-27). Cobblemon's client battle puts the local side first.
	 */
	private static int top() {
		int tiles = 1;
		try {
			com.cobblemon.mod.common.client.battle.ClientBattle battle = com.cobblemon.mod.common.client.CobblemonClient.INSTANCE.getBattle();
			if (battle != null) {
				int count = 0;
				for (com.cobblemon.mod.common.client.battle.ClientBattleActor actor : battle.getSide2().getActors()) {
					count += actor.getActivePokemon().size();
				}
				tiles = Math.max(1, count);
			}
		} catch (RuntimeException ex) {
			// No battle state to read: one tile.
		}
		return (int) Math.round((TOP_ONE_TILE + (tiles - 1) * TILE_STEP) * perGui());
	}

	private static int volumeY() {
		return top() + ROW + GAP;
	}

	/** Top of the button column, under the player. */
	private static int buttonsTop() {
		return volumeY() + VOLUME + GAP + 4;
	}

	private static int titleW() {
		return W - NEXT_W - GAP;
	}

	private static int buttonY(int index) {
		return buttonsTop() + index * (ROW + GAP);
	}

	private static int listX(Screen screen) {
		return x(screen) - LIST_W - 10;
	}

	private static List<BattleButton> shown() {
		return ShowtimeHooks.buttons().stream().filter(button -> button.visible().getAsBoolean()).toList();
	}

	private static List<ResourceLocation> tracks() {
		BattleMusic.Track track = BattleMusic.track();
		return track == null ? List.of() : BattleMusic.allFiles(track).stream().filter(MusicSettings::enabled).toList();
	}

	private static boolean inList(Screen screen, double mx, double my) {
		int rows = Math.min(LIST_ROWS, tracks().size());
		return mx >= listX(screen) && mx < listX(screen) + LIST_W && my >= top() && my < top() + rows * LIST_ROW + 8;
	}

	private static boolean in(double mx, double my, int x, int y, int w, int h) {
		return mx >= x && mx < x + w && my >= y && my < y + h;
	}

	// =====================================================================
	// Clicks (mouse in fine pixels)
	// =====================================================================

	/** True if the click was ours (Cobblemon's screen doesn't see it then). */
	private static boolean click(Screen screen, double mx, double my) {
		int x = x(screen);
		if (listOpen && inList(screen, mx, my)) {
			int index = listScroll + (int) ((my - top() - 4) / LIST_ROW);
			List<ResourceLocation> tracks = tracks();
			if (index >= 0 && index < tracks.size()) {
				BattleMusic.choose(tracks.get(index));
				listOpen = false;
				sound();
			}
			return true;
		}
		if (in(mx, my, x + titleW() + GAP, top(), NEXT_W, ROW)) {
			if (BattleMusic.skippable()) {
				BattleMusic.skip();
			}
			sound();
			return true;
		}
		if (in(mx, my, x, top(), titleW(), ROW)) {
			listOpen = !listOpen && !tracks().isEmpty();
			listScroll = 0;
			sound();
			return true;
		}
		int vy = volumeY();
		if (in(mx, my, x, vy, W, VOLUME)) {
			int barX = x + VOLUME + GAP;
			int barW = W - (VOLUME + GAP) * 2;
			if (mx < barX) {
				setVolume(ShowtimeConfig.musicVolume() - 0.1f);
			} else if (mx < barX + barW) {
				setVolume((float) ((mx - barX) / barW));
			} else {
				setVolume(ShowtimeConfig.musicVolume() + 0.1f);
			}
			sound();
			return true;
		}
		listOpen = false;
		List<BattleButton> shown = shown();
		for (int i = 0; i < shown.size(); i++) {
			if (in(mx, my, x, buttonY(i), W, ROW)) {
				sound();
				if (shown.get(i).clickable().getAsBoolean()) {
					shown.get(i).onClick().run();
				}
				return true;
			}
		}
		return false;
	}

	private static void setVolume(float volume) {
		ShowtimeConfig.setMusicVolume(Math.round(Mth.clamp(volume, 0f, 1f) * 20) / 20f);
		ShowtimeConfig.save();
	}

	private static void sound() {
		Minecraft.getInstance().getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(
				net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK, 1f));
	}

	// =====================================================================
	// Rendering
	// =====================================================================

	private static void render(Screen screen, GuiGraphics g, int mouseX, int mouseY) {
		style = ShowtimeHooks.panelStyle();
		double perGui = perGui();
		double mx = mouseX * perGui;
		double my = mouseY * perGui;
		int x = x(screen);
		int top = top();
		g.pose().pushPose();
		g.pose().translate(0, 0, 400);
		g.pose().scale((float) (1 / perGui), (float) (1 / perGui), 1f);

		// The player: the title (opens the list), next, then − volume +.
		ResourceLocation current = BattleMusic.current();
		String title = current == null ? Component.translatable("cobblemon_battle_showtime.player.none").getString()
				: BattleMusic.title(current);
		boolean hasList = !tracks().isEmpty();
		boolean titleHot = hasList && in(mx, my, x, top, titleW(), ROW);
		key(g, x, top, titleW(), ROW, titleHot);
		int caretRoom = hasList ? 16 : 0;
		label(g, title, x + 10, top, titleW() - 20 - caretRoom, ROW, current == null ? style.dim() : style.text(), false, 0);
		if (hasList) {
			caret(g, x + titleW() - 16, top + ROW / 2, listOpen, titleHot ? style.text() : style.dim());
		}
		int nextX = x + titleW() + GAP;
		boolean skippable = BattleMusic.skippable();
		key(g, nextX, top, NEXT_W, ROW, skippable && in(mx, my, nextX, top, NEXT_W, ROW));
		int iconColor = skippable ? style.text() : style.dim();
		int ncx = nextX + NEXT_W / 2;
		int ncy = top + ROW / 2;
		triangle(g, ncx - 8, ncy, 5, iconColor);
		triangle(g, ncx - 1, ncy, 5, iconColor);
		g.fill(ncx + 5, ncy - 5, ncx + 7, ncy + 6, iconColor);

		int vy = volumeY();
		int barX = x + VOLUME + GAP;
		int barW = W - (VOLUME + GAP) * 2;
		key(g, x, vy, VOLUME, VOLUME, in(mx, my, x, vy, VOLUME, VOLUME));
		g.fill(x + VOLUME / 2 - 5, vy + VOLUME / 2 - 1, x + VOLUME / 2 + 5, vy + VOLUME / 2 + 1, style.text());
		// The volume, sunken: filled in the accent, its value in the middle.
		rim(g, barX, vy, barW, VOLUME);
		g.fill(barX, vy, barX + barW, vy + VOLUME, half(style.well()));
		int filled = Math.round(barW * ShowtimeConfig.musicVolume());
		g.fillGradient(barX, vy, barX + filled, vy + VOLUME, half(style.cyan()), half(darker(style.cyan())));
		sunken(g, barX, vy, barW, VOLUME);
		label(g, Math.round(ShowtimeConfig.musicVolume() * 100) + " %", barX, vy, barW, VOLUME, style.text(), true, 1);
		int plusX = barX + barW + GAP;
		key(g, plusX, vy, VOLUME, VOLUME, in(mx, my, plusX, vy, VOLUME, VOLUME));
		int pcx = plusX + VOLUME / 2;
		int pcy = vy + VOLUME / 2;
		g.fill(pcx - 5, pcy - 1, pcx + 5, pcy + 1, style.text());
		g.fill(pcx - 1, pcy - 5, pcx + 1, pcy + 5, style.text());

		// The other buttons: their state in their label's colour, as the menus' accent labels.
		List<BattleButton> shown = shown();
		for (int i = 0; i < shown.size(); i++) {
			BattleButton button = shown.get(i);
			int y = buttonY(i);
			boolean clickable = button.clickable().getAsBoolean();
			key(g, x, y, W, ROW, clickable && in(mx, my, x, y, W, ROW));
			label(g, button.label().get().toUpperCase(Locale.ROOT), x + 10, y, W - 20, ROW, style.accent(button.color().getAsInt()), true, 1);
		}

		// The track list.
		if (listOpen) {
			List<ResourceLocation> tracks = tracks();
			if (tracks.isEmpty()) {
				listOpen = false;
			} else {
				int lx = listX(screen);
				int rows = Math.min(LIST_ROWS, tracks.size());
				int lh = rows * LIST_ROW + 8;
				rim(g, lx, top, LIST_W, lh);
				g.fillGradient(lx, top, lx + LIST_W, top + lh, 0xFF000000 | style.card(), darker(0xFF000000 | style.card()));
				raised(g, lx, top, LIST_W, lh);
				for (int i = 0; i < rows; i++) {
					ResourceLocation file = tracks.get(listScroll + i);
					int ry = top + 4 + i * LIST_ROW;
					boolean playing = file.equals(current);
					if (in(mx, my, lx, ry, LIST_W, LIST_ROW)) {
						g.fill(lx + 1, ry, lx + LIST_W - 1, ry + LIST_ROW, style.hoverTop());
					}
					if (playing) {
						g.fill(lx + 1, ry + 2, lx + 4, ry + LIST_ROW - 2, style.cyan());
					}
					label(g, BattleMusic.title(file), lx + 12, ry, LIST_W - 28, LIST_ROW, playing ? style.cyan() : style.text(), false, 0, false);
				}
				if (tracks.size() > LIST_ROWS) {
					int thumbH = Math.max(16, rows * LIST_ROW * LIST_ROWS / tracks.size());
					int thumbY = top + 4 + (rows * LIST_ROW - thumbH) * listScroll / Math.max(1, tracks.size() - LIST_ROWS);
					g.fill(lx + LIST_W - 7, thumbY, lx + LIST_W - 3, thumbY + thumbH, style.cyan());
				}
			}
		}
		g.pose().popPose();
	}

	// ---- Shapes (fine pixels) ----

	/** A key as the menus draw one: a dark rim, a gradient, lit top and left, shaded bottom and right. */
	private static void key(GuiGraphics g, int x, int y, int w, int h, boolean hovered) {
		rim(g, x, y, w, h);
		g.fillGradient(x, y, x + w, y + h, half(hovered ? style.hoverTop() : style.top()), half(hovered ? style.hoverBottom() : style.bottom()));
		raised(g, x, y, w, h);
	}

	/** Half as opaque: the keys let the battle show through (2026-11-30); their rims and labels stay solid. */
	private static int half(int color) {
		return ((color >>> 25) << 24) | (color & 0x00FFFFFF);
	}

	/** One fine pixel of dark rim around the box, outside it. */
	private static void rim(GuiGraphics g, int x, int y, int w, int h) {
		int color = FastColor.ARGB32.lerp(0.6f, 0xFF000000 | style.card(), 0xFF000000);
		g.fill(x - 1, y - 1, x + w + 1, y, color);
		g.fill(x - 1, y + h, x + w + 1, y + h + 1, color);
		g.fill(x - 1, y, x, y + h, color);
		g.fill(x + w, y, x + w + 1, y + h, color);
	}

	private static void raised(GuiGraphics g, int x, int y, int w, int h) {
		g.fill(x, y, x + w, y + 1, SHINE);
		g.fill(x, y + 1, x + 1, y + h, SHINE);
		g.fill(x, y + h - 1, x + w, y + h, SHADE);
		g.fill(x + w - 1, y, x + w, y + h - 1, SHADE);
	}

	private static void sunken(GuiGraphics g, int x, int y, int w, int h) {
		g.fill(x, y, x + w, y + 1, SHADE);
		g.fill(x, y + 1, x + 1, y + h, SHADE);
		g.fill(x, y + h - 1, x + w, y + h, SHINE);
		g.fill(x + w - 1, y, x + w, y + h - 1, SHINE);
	}

	/** A triangle pointing right, 2 × {@code size} + 1 high, its middle at {@code cy}. */
	private static void triangle(GuiGraphics g, int x, int cy, int size, int color) {
		for (int row = -size; row <= size; row++) {
			g.fill(x, cy + row, x + size + 1 - Math.abs(row), cy + row + 1, color);
		}
	}

	/** The list's small arrow: down when closed, up when open. */
	private static void caret(GuiGraphics g, int x, int cy, boolean up, int color) {
		for (int row = 0; row < 4; row++) {
			int inset = up ? 3 - row : row;
			int y = cy - 2 + row;
			g.fill(x + inset, y, x + 8 - inset, y + 1, color);
		}
	}

	private static int darker(int color) {
		return FastColor.ARGB32.lerp(0.45f, color, 0xFF000000);
	}

	// ---- Text: two screen pixels per font pixel in the uniform font, one in Minecraft's when that is too wide ----

	private static void label(GuiGraphics g, String text, int x, int y, int w, int h, int color, boolean bold, int spacing) {
		label(g, text, x, y, w, h, color, bold, spacing, true);
	}

	/**
	 * {@code text} in the box, vertically centred, horizontally centred or not: at scale 2, at scale 1 when that is too
	 * wide, cut with "…" only when even that does not fit.
	 */
	private static void label(GuiGraphics g, String text, int x, int y, int w, int h, int color, boolean bold, int spacing,
			boolean center) {
		int scale = width(text, 2, bold, spacing) <= w ? 2 : 1;
		String shown = scale == 2 ? text : fit(text, w, bold, spacing);
		int textW = width(shown, scale, bold, spacing);
		int tx = center ? x + (w - textW) / 2 : x;
		int ty = y + (h - 7 * scale) / 2;
		Font font = Minecraft.getInstance().font;
		g.pose().pushPose();
		g.pose().translate(tx, ty, 0);
		g.pose().scale(scale, scale, 1f);
		float cursor = 0;
		for (int i = 0; i < shown.length(); ) {
			int codePoint = shown.codePointAt(i);
			MutableComponent glyph = styled(new String(Character.toChars(codePoint)), scale, bold);
			g.pose().pushPose();
			g.pose().translate(cursor, 0, 0);
			g.drawString(font, glyph, 0, 0, color, false);
			g.pose().popPose();
			cursor += font.width(glyph) + spacing / (float) scale;
			i += Character.charCount(codePoint);
		}
		g.pose().popPose();
	}

	private static MutableComponent styled(String text, int scale, boolean bold) {
		MutableComponent component = Component.literal(text);
		if (scale >= 2) {
			component = component.withStyle(s -> s.withFont(UNIFORM));
		}
		return bold ? component.withStyle(ChatFormatting.BOLD) : component;
	}

	/** Drawn width in fine pixels, letter spacing included. */
	private static int width(String text, int scale, boolean bold, int spacing) {
		Font font = Minecraft.getInstance().font;
		int total = 0;
		int glyphs = 0;
		for (int i = 0; i < text.length(); ) {
			int codePoint = text.codePointAt(i);
			total += font.width(styled(new String(Character.toChars(codePoint)), scale, bold)) * scale;
			glyphs++;
			i += Character.charCount(codePoint);
		}
		return total + spacing * Math.max(0, glyphs - 1);
	}

	/** At scale 1, cut with "…" to fit {@code max}. */
	private static String fit(String text, int max, boolean bold, int spacing) {
		if (width(text, 1, bold, spacing) <= max) {
			return text;
		}
		String cut = text;
		while (!cut.isEmpty() && width(cut + "…", 1, bold, spacing) > max) {
			cut = cut.substring(0, cut.length() - 1);
		}
		return cut.stripTrailing() + "…";
	}
}
