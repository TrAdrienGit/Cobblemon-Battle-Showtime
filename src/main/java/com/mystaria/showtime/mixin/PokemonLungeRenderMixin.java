package com.mystaria.showtime.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

import com.mystaria.showtime.move.MoveLunge;
import com.mystaria.showtime.move.anime.ShownPosition;

/**
 * Moves the model of a Pokémon: to where the anime-style movement shows it ({@link ShownPosition}), then the lunge of
 * a move without an attack animation ({@link MoveLunge}).
 */
@Mixin(LivingEntityRenderer.class)
abstract class PokemonLungeRenderMixin {

	@Inject(method = "render(Lnet/minecraft/world/entity/LivingEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
			at = @At("HEAD"))
	private void showtime$lunge(LivingEntity entity, float yaw, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, CallbackInfo ci) {
		if (entity instanceof PokemonEntity) {
			Vec3 offset = ShownPosition.offset(entity, partialTick);
			if (offset != Vec3.ZERO) {
				pose.translate(offset.x, offset.y, offset.z);
			}
			MoveLunge.apply(entity, pose, partialTick);
		}
	}
}
