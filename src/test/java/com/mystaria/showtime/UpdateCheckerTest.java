package com.mystaria.showtime;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UpdateCheckerTest {

	@Test
	void theVersionIsTheReleaseTagWithoutItsV() {
		assertEquals("1.7.95", UpdateChecker.version("{\"tag_name\": \"v1.7.95\", \"name\": \"Showtime\"}"));
		assertEquals("1.8.0", UpdateChecker.version("{\"tag_name\": \"1.8.0\"}"));
	}

	@Test
	void versionsCompareAsNumbers() {
		assertTrue(UpdateChecker.compare("1.10.0", "1.9.2") > 0);
		assertTrue(UpdateChecker.compare("1.7.95", "1.7.121") < 0);
		assertEquals(0, UpdateChecker.compare("1.7.95", "1.7.95+build"));
	}
}
