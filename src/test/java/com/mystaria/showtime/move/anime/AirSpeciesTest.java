package com.mystaria.showtime.move.anime;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AirSpeciesTest {

	@Test
	void aTableIsReadByList() {
		AirSpecies.Table table = AirSpecies.parse("{\"flies\":[\"dragonite\"],\"levitates\":[\"unown\"]}");
		assertTrue(table.flies().contains("dragonite"));
		assertTrue(table.levitates().contains("unown"));
		assertFalse(table.flies().contains("unown"));
	}

	@Test
	void aTableWithoutALevitatingListStillReads() {
		AirSpecies.Table table = AirSpecies.parse("{\"flies\":[\"zapdos\"]}");
		assertTrue(table.levitates().isEmpty());
	}

	@Test
	void theShippedTableKnowsTheFlyersSeenWalkingOnAServer() {
		// These were all taken for walkers in game, the client having no behaviour data (2026-12-07).
		for (String species : new String[] {"dragonite", "zapdos", "moltres", "corviknight", "charizard", "celesteela"}) {
			assertTrue(AirSpecies.flies(species), species);
		}
		assertTrue(AirSpecies.flies("Dragonite"), "any case");
		assertFalse(AirSpecies.flies("heatran"));
		assertFalse(AirSpecies.flies("tyranitar"));
		assertFalse(AirSpecies.flies(null));
	}
}
