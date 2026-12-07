package com.mystaria.showtime.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.cobblemon.mod.common.entity.PoseType;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;

import com.mystaria.showtime.move.anime.Choreographer;

/**
 * A Pokémon the anime-style movement moves is drawn walking (or flying), though its entity stands still: Cobblemon picks
 * a model's pose from this pose type (plan §4.2). Client entities only; the server's own stay untouched.
 */
@Mixin(value = PokemonEntity.class, remap = false)
abstract class PokemonEntityPoseMixin {

	@Inject(method = "getCurrentPoseType", at = @At("HEAD"), cancellable = true)
	private void showtime$movingPose(CallbackInfoReturnable<PoseType> cir) {
		PokemonEntity self = (PokemonEntity) (Object) this;
		if (!self.level().isClientSide()) {
			return;
		}
		PoseType moving = Choreographer.movingPose(self, self.getEntityData().get(PokemonEntity.getPOSE_TYPE()));
		if (moving != null) {
			cir.setReturnValue(moving);
		}
	}
}
