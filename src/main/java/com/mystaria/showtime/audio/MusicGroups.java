package com.mystaria.showtime.audio;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;

/**
 * The music lists' foldable groups (2026-12-13): one per game ("opus") of the resource pack's file names, so a long
 * list stays easy to walk through. Groups are sorted by their shown name; files of no known game come last, together.
 * Pure logic, without Minecraft, so it is unit tested.
 */
public final class MusicGroups {

	/** The group id of the files whose game is not known. */
	public static final String OTHER = "other";

	/** A game's files, in the order given. {@code id}: the game code ({@code gsc}), or {@link #OTHER}. */
	public record Group<T>(String id, List<T> items) {
	}

	private MusicGroups() {
	}

	/**
	 * Groups {@code items} by {@code game} (null: {@link #OTHER}), sorted by {@code name} of the group id, case and
	 * accents aside; the items keep their order inside a group.
	 */
	public static <T> List<Group<T>> group(List<T> items, Function<T, String> game, Function<String, String> name) {
		Map<String, List<T>> byGame = new LinkedHashMap<>();
		for (T item : items) {
			String id = game.apply(item);
			byGame.computeIfAbsent(id == null ? OTHER : id, key -> new ArrayList<>()).add(item);
		}
		List<Group<T>> groups = new ArrayList<>();
		byGame.forEach((id, list) -> groups.add(new Group<>(id, List.copyOf(list))));
		Comparator<Group<T>> order = Comparator.comparing(each -> OTHER.equals(each.id()));
		groups.sort(order.thenComparing(each -> sortKey(name.apply(each.id()))));
		return groups;
	}

	/** "Écarlate" sorts with "E": accents and case left aside. */
	static String sortKey(String shown) {
		return java.text.Normalizer.normalize(shown, java.text.Normalizer.Form.NFD).replaceAll("\\p{M}", "")
				.toLowerCase(Locale.ROOT);
	}
}
