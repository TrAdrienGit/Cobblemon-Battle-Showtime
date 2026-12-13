package com.mystaria.showtime.audio;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

class MusicGroupsTest {

	private static final Map<String, String> NAMES = Map.of("gsc", "Or, Argent et Cristal", "stadium2", "Stadium 2",
			"sv", "Écarlate et Violet", MusicGroups.OTHER, "Autres");

	private static String game(String file) {
		String code = file.substring(0, file.indexOf('_'));
		return NAMES.containsKey(code) ? code : null;
	}

	@Test
	void groupsByGameSortedByNameWithUnknownGamesLast() {
		List<String> files = List.of("stadium2_gym", "gsc_rival", "zzz_fan", "sv_wild", "gsc_champion", "aaa_fan");

		List<MusicGroups.Group<String>> groups = MusicGroups.group(files, MusicGroupsTest::game, NAMES::get);

		assertEquals(List.of("sv", "gsc", "stadium2", MusicGroups.OTHER), groups.stream().map(MusicGroups.Group::id).toList());
		assertEquals(List.of("gsc_rival", "gsc_champion"), groups.get(1).items());
		assertEquals(List.of("zzz_fan", "aaa_fan"), groups.get(3).items());
	}

	@Test
	void noFilesNoGroups() {
		assertEquals(List.of(), MusicGroups.group(List.<String>of(), MusicGroupsTest::game, NAMES::get));
	}
}
