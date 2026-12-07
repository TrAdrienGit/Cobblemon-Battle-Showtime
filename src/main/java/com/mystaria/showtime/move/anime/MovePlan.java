package com.mystaria.showtime.move.anime;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

/**
 * What a move makes its user do in the V3 movement (anime-movement-plan.md §8), from its damage category and its tags
 * in {@code choreography.json} (written by {@code tools/choreography.py} from the battle engine's move data). Pure logic
 * once the table is read.
 */
public final class MovePlan {

	/** The way a move moves its user. */
	public enum Kind {
		/** A physical move that touches its target: to contact, the hit, it stays there. */
		DASH,
		/** A physical move from afar (Earthquake) or a status move on the opponent: a step forward, it stays there. */
		STEP,
		/** A special move: it plants where it is. */
		PLANT,
		/** Aimed at itself or its side: no travel (the hop in place stays {@code MoveLunge}'s). */
		SELF,
		/** Protect and its kin, Substitute: back home first, then it holds. */
		HOME,
		/** A two-turn move: charges at home on the first turn, then fires as its kind says. */
		CHARGE,
		/** Out of reach for a turn (Fly, Dig): left alone until the air layer (step 4). */
		NONE
	}

	private static final String TABLE = "/assets/cobblemon_battle_showtime/choreography.json";
	private static Map<String, Set<String>> tags;

	private MovePlan() {
	}

	/** The kind of a move, its {@code category} being "physical", "special" or "status". */
	public static Kind kind(String category, Set<String> tags) {
		if (tags.contains("semi")) {
			return Kind.NONE;
		}
		if (tags.contains("protect") || tags.contains("substitute")) {
			return Kind.HOME;
		}
		if (tags.contains("charge")) {
			return Kind.CHARGE;
		}
		if (tags.contains("self")) {
			return Kind.SELF;
		}
		if ("physical".equals(category)) {
			return tags.contains("contact") ? Kind.DASH : Kind.STEP;
		}
		return "status".equals(category) ? Kind.STEP : Kind.PLANT;
	}

	/** The kind of a two-turn move on its second turn, when it fires. */
	public static Kind fired(String category, Set<String> tags) {
		Set<String> rest = new HashSet<>(tags);
		rest.remove("charge");
		return kind(category, rest);
	}

	/** A move's tags; none for a move the table doesn't know. */
	public static Set<String> tags(String move) {
		if (tags == null) {
			tags = load();
		}
		return move == null ? Set.of() : tags.getOrDefault(move, Set.of());
	}

	/** Reads a table: move id to its list of tags. */
	static Map<String, Set<String>> parse(String json) {
		Map<String, Set<String>> table = new HashMap<>();
		JsonObject root = JsonParser.parseString(json).getAsJsonObject();
		for (Map.Entry<String, JsonElement> entry : root.entrySet()) {
			Set<String> set = new HashSet<>();
			for (JsonElement tag : entry.getValue().getAsJsonArray()) {
				set.add(tag.getAsString());
			}
			table.put(entry.getKey(), Set.copyOf(set));
		}
		return table;
	}

	private static Map<String, Set<String>> load() {
		try (InputStream in = MovePlan.class.getResourceAsStream(TABLE)) {
			if (in == null) {
				return Map.of();
			}
			return parse(new String(in.readAllBytes(), StandardCharsets.UTF_8));
		} catch (Exception ex) {
			// A broken table only loses the special rules: every move then moves by its category.
			org.slf4j.LoggerFactory.getLogger("cobblemon_battle_showtime").warn("Unreadable choreography table", ex);
			return Map.of();
		}
	}
}
