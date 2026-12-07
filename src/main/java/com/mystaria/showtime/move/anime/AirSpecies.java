package com.mystaria.showtime.move.anime;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Set;

/**
 * The species that are in the air by nature, from {@code air_species.json} (written by {@code tools/air_species.py}
 * from Cobblemon's species files). Cobblemon does not send a species' behaviour to clients, so on a server the client
 * took every Pokémon for a walker (2026-12-07): this table is what the client knows instead. Pure logic once loaded.
 */
public final class AirSpecies {

	private static final String TABLE = "/assets/cobblemon_battle_showtime/air_species.json";
	private static Table table;

	/** The flyers and the levitating species, by species id ({@code dragonite}). */
	record Table(Set<String> flies, Set<String> levitates) {
	}

	private AirSpecies() {
	}

	/** Whether Cobblemon makes this species fly. */
	public static boolean flies(String species) {
		return species != null && table().flies().contains(species.toLowerCase(java.util.Locale.ROOT));
	}

	/** Whether this species levitates (Levitate) without being a flyer. */
	public static boolean levitates(String species) {
		return species != null && table().levitates().contains(species.toLowerCase(java.util.Locale.ROOT));
	}

	static Table parse(String json) {
		JsonObject root = JsonParser.parseString(json).getAsJsonObject();
		return new Table(read(root, "flies"), read(root, "levitates"));
	}

	private static Set<String> read(JsonObject root, String key) {
		Set<String> set = new HashSet<>();
		if (root.has(key)) {
			for (JsonElement species : root.getAsJsonArray(key)) {
				set.add(species.getAsString());
			}
		}
		return Set.copyOf(set);
	}

	private static Table table() {
		if (table == null) {
			table = load();
		}
		return table;
	}

	private static Table load() {
		try (InputStream in = AirSpecies.class.getResourceAsStream(TABLE)) {
			if (in != null) {
				return parse(new String(in.readAllBytes(), StandardCharsets.UTF_8));
			}
		} catch (Exception ex) {
			// A broken table only loses the air layer: every Pokémon then walks, as before step 4.
			org.slf4j.LoggerFactory.getLogger("cobblemon_battle_showtime").warn("Unreadable air species table", ex);
		}
		return new Table(Set.of(), Set.of());
	}
}
