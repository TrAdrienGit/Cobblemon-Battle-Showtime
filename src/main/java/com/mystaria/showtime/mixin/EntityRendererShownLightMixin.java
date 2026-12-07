package com.mystaria.showtime.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;

import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import com.mystaria.showtime.move.anime.ShownPosition;

/**
 * A Pokémon the anime-style movement draws away from its entity is lit by the blocks where it is shown, not where its
 * entity stands (plan §4.5): else it walked into a shadow it didn't cast, or out of one lit.
 */
@Mixin(EntityRenderer.class)
abstract class EntityRendererShownLightMixin<T extends Entity> {

	@Shadow
	protected abstract int getBlockLightLevel(T entity, BlockPos pos);

	@Shadow
	protected abstract int getSkyLightLevel(T entity, BlockPos pos);

	@Inject(method = "getPackedLightCoords", at = @At("HEAD"), cancellable = true)
	private void showtime$shownLight(T entity, float partialTick, CallbackInfoReturnable<Integer> cir) {
		if (!(entity instanceof PokemonEntity)) {
			return;
		}
		Vec3 offset = ShownPosition.offset(entity, partialTick);
		if (offset == Vec3.ZERO) {
			return;
		}
		BlockPos at = BlockPos.containing(entity.getEyePosition(partialTick).add(offset));
		cir.setReturnValue(LightTexture.pack(getBlockLightLevel(entity, at), getSkyLightLevel(entity, at)));
	}
}
