package net.carriercommander.network.model.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Config JSON parsing (ENG-1): the shipped {@code /GameConfigs} resources are
 * deserialized with a plain {@link ObjectMapper} exactly like
 * {@code StateMainMenu.loadConfigs} does, and a round-trip through Jackson is
 * asserted so the wire/lobby model cannot silently drift from the JSON.
 */
class GameConfigJsonTest {

	private final ObjectMapper mapper = new ObjectMapper();

	@Test
	void defaultConfigParses() throws Exception {
		GameConfig config = mapper.readValue(
				getResource("GameConfigs/Default.json"), GameConfig.class);

		assertEquals("Standard", config.getName());
		assertNotNull(config.getIslands());
		assertTrue(config.getIslands().size() >= 8);
		assertNotNull(config.getConnections());
		assertNotNull(config.getGameTypes());
		assertTrue(config.getGameTypes().size() >= 1);
	}

	@Test
	void miniConfigParses() throws Exception {
		GameConfig config = mapper.readValue(
				getResource("GameConfigs/Mini.json"), GameConfig.class);

		assertEquals("Mini", config.getName());
		assertEquals(3, config.getIslands().size());
		assertEquals(1, config.getConnections().size());
	}

	@Test
	void islandFieldsRoundTrip() throws Exception {
		GameConfig config = mapper.readValue(
				getResource("GameConfigs/Mini.json"), GameConfig.class);
		Island island = config.getIslands().stream()
				.filter(i -> i.getName().equals("Vulcan"))
				.findFirst()
				.orElseThrow();

		assertEquals(253, island.getX());
		assertEquals(-292, island.getZ());
		// y is an int in the model; the JSON's -0.1 truncates on purpose
		assertEquals(0, island.getY());
	}

	@Test
	void gameTypeCarriesPlayerConfigs() throws Exception {
		GameConfig config = mapper.readValue(
				getResource("GameConfigs/Mini.json"), GameConfig.class);
		GameType gameType = config.getGameTypes().get(0);

		assertNotNull(gameType.getName());
		List<PlayerConfig> players = gameType.getPlayer();
		assertTrue(players.size() >= 1);
		PlayerConfig player = players.get(0);
		assertNotNull(player.getIslands());
		assertTrue(players.size() >= 1);
	}

	@Test
	void configSurvivesJsonRoundTrip() throws Exception {
		GameConfig config = mapper.readValue(
				getResource("GameConfigs/Mini.json"), GameConfig.class);

		String json = mapper.writeValueAsString(config);
		GameConfig copy = mapper.readValue(json, GameConfig.class);

		assertEquals(config.getName(), copy.getName());
		assertEquals(config.getIslands().size(), copy.getIslands().size());
		assertEquals(config.getConnections().size(), copy.getConnections().size());
		assertEquals(config.getGameTypes().size(), copy.getGameTypes().size());
		assertEquals(config.getGameTypes().get(0).getName(), copy.getGameTypes().get(0).getName());
		assertEquals(config.getGameTypes().get(0).getPlayer().size(),
				copy.getGameTypes().get(0).getPlayer().size());
	}

	private java.io.InputStream getResource(String path) {
		java.io.InputStream stream = getClass().getClassLoader().getResourceAsStream(path);
		assertNotNull(stream, "missing test resource " + path);
		return stream;
	}
}
