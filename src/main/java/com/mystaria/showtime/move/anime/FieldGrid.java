package com.mystaria.showtime.move.anime;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

import com.mystaria.showtime.battle.BattleField;

import net.minecraft.world.phys.Vec3;

/**
 * The field cut into cells of one block, Minecraft's own grid (anime-movement-plan.md §5): built once when the field is
 * set, each cell knows its floor and whether water stands on it. Choosing a spot is a search among cells, the same on
 * every client; the movement itself follows curves, never cell to cell.
 *
 * <p>The rectangle is first sized from the battle (how far apart the trainers stand, how big the Pokémon are), then
 * surveyed ({@link #keepConnected}): only the flat ground joined to where the Pokémon were sent out, under no low
 * ceiling, is kept, so walls, stands, stairs and lava round an arena are left out whatever its size (2026-12-07: a
 * Pokémon ended on the stands of a built arena).
 */
public final class FieldGrid {

	/** The highest step between a spot's floor and the floor it is compared with: more is a wall or a pit. */
	public static final double STEP = 1.5;

	/** The highest step between two neighbouring cells of the surveyed field: a slab, not a stair of the stands. */
	public static final double FLAT_STEP = 0.6;
	/**
	 * The surveyed field's floor stays this close to the floor where a Pokémon was sent out: a slab's height, so slab
	 * then stair never climbs onto the stands.
	 */
	public static final double FLAT_RISE = 0.6;
	/** How high a ceiling is looked for. */
	public static final double HEADROOM_SEARCH = 8;
	/** A survey keeping fewer cells than this failed (sent out on a pillar...): the whole rectangle is kept. */
	static final int MIN_REGION = 9;

	/**
	 * One block column of the field. {@code floor} is NaN over a hole; {@code headroom}: the room over the floor before
	 * a ceiling.
	 */
	public record Cell(int x, int z, double floor, boolean water, double headroom) {

		public Cell(int x, int z, double floor, boolean water) {
			this(x, z, floor, water, HEADROOM_SEARCH);
		}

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
	/** The surveyed cells, or null: the whole rectangle. */
	private Set<Long> region;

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
				if (!grid.inRectangle(new Vec3(x + 0.5, groundY, z + 0.5))) {
					continue;
				}
				double floor = ground.floor(x, z, groundY);
				double headroom = Double.isNaN(floor) ? HEADROOM_SEARCH : ground.headroom(x, z, floor, HEADROOM_SEARCH);
				Cell cell = new Cell(x, z, floor, !Double.isNaN(floor) && ground.water(x, z, floor), headroom);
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

	/** Whether a world point lies over the field (its height aside): its rectangle, and the surveyed part of it. */
	public boolean inside(Vec3 world) {
		return inRectangle(world) && (region == null
				|| region.contains(key((int) Math.floor(world.x), (int) Math.floor(world.z))));
	}

	private boolean inRectangle(Vec3 world) {
		Vec3 local = field.toLocal(world);
		return Math.abs(local.x) <= halfLength && Math.abs(local.z) <= halfWidth;
	}

	/**
	 * The survey: keeps only the cells joined to the {@code seeds} (where the Pokémon were sent out) by flat ground — each
	 * step between neighbours at most {@link #FLAT_STEP}, every floor within {@link #FLAT_RISE} of its seed's floor (a
	 * seed far from {@code groundY}, the battle's ground, is no seed), at
	 * least {@code needHeadroom} under any ceiling. Water joins the field (a pool in the arena) but leads nowhere higher.
	 * Returns how many cells are kept; a survey keeping too few keeps the whole rectangle.
	 */
	public int keepConnected(List<Vec3> seeds, double groundY, double needHeadroom) {
		Set<Long> kept = new HashSet<>();
		ArrayDeque<Cell> queue = new ArrayDeque<>();
		// Each cell remembers the floor of the seed it was reached from: the rise is measured from there.
		Map<Long, Double> base = new HashMap<>();
		for (Vec3 seed : seeds) {
			Cell cell = cellAt(seed);
			if (cell != null && !Double.isNaN(cell.floor()) && Math.abs(cell.floor() - groundY) <= FLAT_RISE + FLAT_STEP
					&& kept.add(key(cell.x(), cell.z()))) {
				base.put(key(cell.x(), cell.z()), cell.floor());
				queue.add(cell);
			}
		}
		int[][] around = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
		while (!queue.isEmpty()) {
			Cell from = queue.poll();
			for (int[] d : around) {
				Cell next = cells.get(key(from.x() + d[0], from.z() + d[1]));
				double floor = base.get(key(from.x(), from.z()));
				if (next == null || kept.contains(key(next.x(), next.z())) || !joins(from, next, floor, needHeadroom)) {
					continue;
				}
				kept.add(key(next.x(), next.z()));
				base.put(key(next.x(), next.z()), floor);
				queue.add(next);
			}
		}
		region = kept.size() < MIN_REGION ? null : kept;
		return region == null ? cells.size() : region.size();
	}

	private static boolean joins(Cell from, Cell next, double groundY, double needHeadroom) {
		if (Double.isNaN(next.floor()) || next.headroom() < needHeadroom) {
			return false;
		}
		if (next.water()) {
			return true;
		}
		return Math.abs(next.floor() - groundY) <= FLAT_RISE && (from.water() || Math.abs(next.floor() - from.floor()) <= FLAT_STEP);
	}

	/**
	 * How far the field reaches along its axis from its centre: beyond both Pokémon by room for the bigger one to move,
	 * and to the trainers. {@code trainerGap}: between the trainers; {@code gap}: between the Pokémon; {@code biggest}:
	 * the bigger Pokémon's size.
	 */
	public static double halfLength(double trainerGap, double gap, double biggest) {
		return Math.min(MAX_HALF, Math.max(gap / 2 + 3 + biggest, trainerGap / 2));
	}

	/** How far the field reaches across: wider for trainers far apart and for big Pokémon. */
	public static double halfWidth(double trainerGap, double biggest) {
		return Math.max(5, Math.min(12, trainerGap * 0.4 + biggest));
	}

	/** Never farther than this along the axis: the watchdog's reach. */
	static final double MAX_HALF = 20;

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
		return ordered.stream().filter(c -> region == null || region.contains(key(c.x(), c.z()))).filter(accept)
				.min(Comparator.<Cell>comparingDouble(c -> sq(c.x() + 0.5 - from.x) + sq(c.z() + 0.5 - from.z))
						.thenComparingInt(Cell::x).thenComparingInt(Cell::z))
				.orElse(null);
	}

	private static double sq(double v) {
		return v * v;
	}
}
