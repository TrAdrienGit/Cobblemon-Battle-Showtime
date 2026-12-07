package com.mystaria.showtime.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArgs;
import org.spongepowered.asm.mixin.injection.invoke.arg.Args;

import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.world.entity.LivingEntity;

import com.mystaria.showtime.emote.TrainerEmotes;

/**
 * A battle's trainers are drawn turned to their opponent (2026-10-30: they look each other in the eyes), on this
 * client only, whatever their player looks at ({@link TrainerEmotes#facingYaw}). So is a Pokémon the anime-style
 * movement shows away from its entity ({@code Choreographer#facingYaw}).
 */
@Mixin(LivingEntityRenderer.class)
abstract class LivingEntityRendererFacingMixin {

	@ModifyArgs(method = "render(Lnet/minecraft/world/entity/LivingEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
			at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/entity/LivingEntityRenderer;setupRotations(Lnet/minecraft/world/entity/LivingEntity;Lcom/mojang/blaze3d/vertex/PoseStack;FFFF)V"))
	private void showtime$faceOpponent(Args args) {
		LivingEntity entity = args.get(0);
		float bodyYaw = args.get(3);
		Float preview = com.mystaria.showtime.gui.MenuPreview.facingYaw(entity);
		if (preview != null) {
			args.set(3, preview);
		} else if (entity instanceof com.cobblemon.mod.common.entity.pokemon.PokemonEntity) {
			args.set(3, com.mystaria.showtime.move.anime.Choreographer.facingYaw(entity, bodyYaw, args.get(4)));
		} else {
			args.set(3, TrainerEmotes.facingYaw(entity, bodyYaw));
		}
	}
}
