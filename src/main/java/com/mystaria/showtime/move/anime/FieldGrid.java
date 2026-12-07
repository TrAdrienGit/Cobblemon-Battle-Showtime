package com.mystaria.showtime.move.anime;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

import com.mystaria.showtime.battle.BattleField;

import net.minecraft.world.phys.Vec3;

/**
 * The field cut into cells of one block, Minecraft's own grid (anime-movement-plan.md §5): built once when the field is
 * set, each cell knows its floor and whether water stands on it. Choosing a spot is a search among cells, the same on
 * every client; the movement itself follows curves, never cell to cell.
 */
public final class FieldGrid {

	/** The highest step between a spot's floor and the floor it is compared with: more is a wall or a pit. */
	public static final double STEP = 1.5;

	/** One block column of the field. {@code floor} is NaN over a hole. */
	public record Cell(int x, int z, double floor, boolean water) {

		/** The middle of the cell, on its floor. */
		public Vec3 centre() {
			return new Vec3(x + 0.5, floor, z + 0.5);
		}

		/** Whether a walking Pokémon can stand here, its ground being at {@code groundY}. */
		public boolean walkable(double groundY) {
			return !Double.isNaN(floor) && !water && Math.abs(floor - groundY) <= STEP;
		}
	}

	private final BattleField field;
	private final double halfLength;
	private final double halfWidth;
	private final Map<Long, Cell> cells = new HashMap<>();
	private final List<Cell> ordered = new ArrayList<>();

	private FieldGrid(BattleField field, double halfLength, double halfWidth) {
		this.field = field;
		this.halfLength = halfLength;
		this.halfWidth = halfWidth;
	}

	/**
	 * The cells of the rectangle {@code halfLength} blocks along the field's axis on each side of its centre and
	 * {@code halfWidth} across, their floors searched near {@code groundY}.
	 */
	public static FieldGrid build(BattleField field, double halfLength, double halfWidth, double groundY, Ground ground) {
		FieldGrid grid = new FieldGrid(field, halfLength, halfWidth);
		double reach = Math.hypot(halfLength, halfWidth) + 1;
		int minX = (int) Math.floor(field.center().x - reach);
		int maxX = (int) Math.ceil(field.center().x + reach);
		int minZ = (int) Math.floor(field.center().z - reach);
		int maxZ = (int) Math.ceil(field.center().z + reach);
		for (int x = minX; x <= maxX; x++) {
			for (int z = minZ; z <= maxZ; z++) {
				if (!grid.inside(new Vec3(x + 0.5, groundY, z + 0.5))) {
					continue;
				}
				double floor = ground.floor(x, z, groundY);
				Cell cell = new Cell(x, z, floor, !Double.isNaN(floor) && ground.water(x, z, floor));
				grid.cells.put(key(x, z), cell);
				grid.ordered.add(cell);
			}
		}
		return grid;
	}

	private static long key(int x, int z) {
		return ((long) x << 32) ^ (z & 0xFFFFFFFFL);
	}

	public BattleField field() {
		return field;
	}

	/** Whether a world point lies over the field's rectangle (its height aside). */
	public boolean inside(Vec3 world) {
		Vec3 local = field.toLocal(world);
		return Math.abs(local.x) <= halfLength && Math.abs(local.z) <= halfWidth;
	}

	/** The cell under a world point, or null outside the field. */
	public Cell cellAt(Vec3 world) {
		return cells.get(key((int) Math.floor(world.x), (int) Math.floor(world.z)));
	}

	public int size() {
		return cells.size();
	}

	/**
	 * The cell nearest to {@code from} (horizontally) that {@code accept} takes, or null when none does. Ties go to the
	 * smaller x, then z, so every client picks the same one.
	 */
	public Cell nearest(Vec3 from, Predicate<Cell> accept) {
		return ordered.stream().filter(accept)
				.min(Comparator.<Cell>comparingDouble(c -> sq(c.x() + 0.5 - from.x) + sq(c.z() + 0.5 - from.z))
						.thenComparingInt(Cell::x).thenComparingInt(Cell::z))
				.orElse(null);
	}

	private static double sq(double v) {
		return v * v;
	}
}
