package com.mystaria.showtime;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;

import com.mystaria.showtime.audio.BattleMusic;
import com.mystaria.showtime.battle.BattleCameraDirector;
import com.mystaria.showtime.battle.BattleCinematic;
import com.mystaria.showtime.battle.BattleScreenButtons;
import com.mystaria.showtime.battle.BattleShowtime;
import com.mystaria.showtime.classic.ClassicBattles;

/**
 * Cobblemon Battle Showtime: the staging of battles (camera, intros, set pieces, music), on its own or for Phantasmon. Wires
 * the tick, the render passes, the battle screen's buttons and the trainers' emotes. No commands (2026-11-06: one menu, one key).
 */
public class CobblemonBattleShowtime implements ClientModInitializer {

	/**
	 * Showtime's only key: its menu — the trainer's animation profile, the music (Phantasmon's own music menu when it
	 * is installed) and the settings. Unbound by default since 2026-12-06 (modpacks have keys enough): the player binds
	 * it in Options → Controls, or opens the menu from Mod Menu.
	 */
	private static final net.minecraft.client.KeyMapping MENU_KEY = new net.minecraft.client.KeyMapping(
			"key.cobblemon_battle_showtime.menu", com.mojang.blaze3d.platform.InputConstants.UNKNOWN.getValue(), "key.categories.cobblemon_battle_showtime");

	/** Move steps owed to the effects' speed (API 1.8), carried from one tick to the next. */
	private static float moveSteps;

	/** Whether a key pressed in a screen is the menu's: pressed again, it closes the menu. */
	public static boolean isMenuKey(int keyCode, int scanCode) {
		return MENU_KEY.matches(keyCode, scanCode);
	}

	@Override
	public void onInitializeClient() {
		net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper.registerKeyBinding(MENU_KEY);
		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			while (MENU_KEY.consumeClick()) {
				client.setScreen(new com.mystaria.showtime.gui.ShowtimeMenuScreen(null));
			}
			BattleCinematic.tick();
			com.mystaria.showtime.battle.BattleCameraDirector.tick();
			com.mystaria.showtime.move.anime.ShownPosition.tick();
			com.mystaria.showtime.move.anime.Choreographer.tick();
			BattleShowtime.tick();
			BattleMusic.tick();
			ClassicBattles.tick();
			com.mystaria.showtime.emote.TrainerEmotes.tick();
			com.mystaria.showtime.ambiance.BattleAmbiance.tick();
			// Moves follow the effects' speed (API 1.8): several steps a tick when a battle is replayed faster.
			moveSteps += com.mystaria.showtime.api.ShowtimeHooks.effectSpeed();
			int steps = (int) moveSteps;
			moveSteps -= steps;
			for (int i = 0; i < steps; i++) {
				com.mystaria.showtime.move.MoveEffects.tick();
			}
			com.mystaria.showtime.classic.BallSignals.tick();
			com.mystaria.showtime.move.BallOpening.tick();
			com.mystaria.showtime.move.BallRecall.tick();
			com.mystaria.showtime.move.FieldEffects.tick();
			com.mystaria.showtime.move.PokemonEffects.tick();
		});
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			ClassicBattles.reset();
			com.mystaria.showtime.emote.TrainerEmotes.reset();
			com.mystaria.showtime.ambiance.BattleAmbiance.end();
			com.mystaria.showtime.move.MoveEffects.reset();
			com.mystaria.showtime.move.BallOpening.reset();
			com.mystaria.showtime.move.BallRecall.reset();
			com.mystaria.showtime.move.FieldEffects.reset();
			com.mystaria.showtime.move.PokemonEffects.reset();
			com.mystaria.showtime.move.anime.ShownPosition.reset();
			com.mystaria.showtime.move.anime.Choreographer.reset();
			BattleMusic.stop();
			BattleCameraDirector.stop();
			BattleShowtime.clear();
			BattleCinematic.stop();
		});
		WorldRenderEvents.AFTER_ENTITIES.register(BattleCinematic::renderWorld);
		WorldRenderEvents.AFTER_ENTITIES.register(com.mystaria.showtime.ambiance.BattleAmbiance::render);
		WorldRenderEvents.AFTER_ENTITIES.register(com.mystaria.showtime.move.MoveEffects::render);
		WorldRenderEvents.AFTER_ENTITIES.register(com.mystaria.showtime.move.BallOpening::render);
		WorldRenderEvents.AFTER_ENTITIES.register(com.mystaria.showtime.move.BallRecall::render);
		WorldRenderEvents.AFTER_ENTITIES.register(com.mystaria.showtime.move.FieldEffects::render);
		WorldRenderEvents.AFTER_ENTITIES.register(com.mystaria.showtime.move.PokemonEffects::render);
		WorldRenderEvents.AFTER_ENTITIES.register(com.mystaria.showtime.battle.SetPieceScene::render);
		HudRenderCallback.EVENT.register((graphics, tickCounter) -> {
			com.mystaria.showtime.ambiance.BattleAmbiance.renderHud(graphics);
			BattleCinematic.renderHud(graphics);
		});
		com.mystaria.showtime.ambiance.Ambiances.register();
		com.mystaria.showtime.move.MoveSpecs.register();
		BattleScreenButtons.register();
		UpdateChecker.register();
	}
}
