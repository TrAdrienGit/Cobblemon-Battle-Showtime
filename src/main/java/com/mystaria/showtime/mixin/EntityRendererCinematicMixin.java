package com.mystaria.showtime.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.world.entity.Entity;

import com.mystaria.showtime.battle.BattleCinematic;

/**
 * The intro's two trainers are drawn however far the camera stands ({@link BattleCinematic#forcedVisible}). A Pokémon
 * the anime-style movement draws away from its entity is culled by the box where it is shown, not by its entity's
 * (plan §4.5: else it vanished while its entity was off screen). One out of sight between the two turns of Fly or
 * Dig is not drawn.
 */
@Mixin(EntityRenderer.class)
abstract class EntityRendererCinematicMixin {

	@Inject(method = "shouldRender", at = @At("HEAD"), cancellable = true)
	private void showtime$introTrainers(Entity entity, Frustum frustum, double camX, double camY, double camZ,
			CallbackInfoReturnable<Boolean> cir) {
		if (com.mystaria.showtime.battle.BattleShowtime.hides(entity)
				|| com.mystaria.showtime.move.anime.Choreographer.hidden(entity)) {
			// Or out of sight between the two turns of Fly, Dig, Phantom Force (plan §7).
			// A set piece's backdrop stands in for the world: only its trainer and Pokémon are on it (2026-11-25).
			cir.setReturnValue(false);
		} else if (BattleCinematic.forcedVisible(entity)) {
			cir.setReturnValue(true);
		} else if (entity instanceof com.cobblemon.mod.common.entity.pokemon.PokemonEntity
				&& com.mystaria.showtime.move.anime.ShownPosition.offset(entity, 1f) != net.minecraft.world.phys.Vec3.ZERO
				&& frustum.isVisible(com.mystaria.showtime.move.anime.ShownPosition.box(entity).inflate(1.0))) {
			cir.setReturnValue(true);
		}
	}
}
