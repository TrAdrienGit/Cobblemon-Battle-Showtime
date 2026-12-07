package com.mystaria.showtime.move.anime;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * The real world's ground, read from its blocks' collision shapes. The Pokémon stand on the real world even when a
 * block stadium is drawn over it, so this is the ground their spots are checked against.
 */
public final class WorldGround implements Ground {

	/** How far above and below the reference height a floor is searched for. */
	private static final int ABOVE = 2;
	private static final int BELOW = 4;

	private final Level level;

	public WorldGround(Level level) {
		this.level = level;
	}

	@Override
	public double floor(int x, int z, double nearY) {
		int top = (int) Math.floor(nearY) + ABOVE;
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		for (int y = top; y >= top - ABOVE - BELOW; y--) {
			pos.set(x, y, z);
			if (!level.isLoaded(pos)) {
				return Double.NaN;
			}
			BlockState state = level.getBlockState(pos);
			VoxelShape shape = state.getCollisionShape(level, pos);
			if (!shape.isEmpty()) {
				return y + shape.max(Direction.Axis.Y);
			}
		}
		return Double.NaN;
	}

	@Override
	public double headroom(int x, int z, double floorY, double upTo) {
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		int first = (int) Math.floor(floorY + 1.0E-3);
		for (int y = first; y <= (int) Math.floor(floorY + upTo); y++) {
			pos.set(x, y, z);
			if (!level.isLoaded(pos)) {
				return upTo;
			}
			VoxelShape shape = level.getBlockState(pos).getCollisionShape(level, pos);
			if (!shape.isEmpty()) {
				double bottom = y + shape.min(Direction.Axis.Y);
				if (bottom > floorY + 1.0E-3) {
					return Math.min(upTo, bottom - floorY);
				}
			}
		}
		return upTo;
	}

	@Override
	public boolean water(int x, int z, double floorY) {
		// Water has no collision shape: the floor found under it is the bed, with the water standing on it.
		return level.getFluidState(BlockPos.containing(x + 0.5, floorY + 0.1, z + 0.5)).is(FluidTags.WATER);
	}
}
