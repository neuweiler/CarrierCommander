package net.carriercommander.network.model.player;

import net.carriercommander.objects.GameItem;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests the dirty-flag/queue semantics of {@link PlayerData} with a plain
 * {@link GameItem} (no control attached, so only create/remove bookkeeping
 * is exercised; motion sampling needs a live physics space and is covered by
 * the runtime integration test).
 */
class PlayerDataTest {

	@Test
	void collectUpdatesDrainsQueue() {
		PlayerData playerData = new PlayerData();
		playerData.setId(3);

		GameItem item = new GameItem("carrier");
		seed(playerData, item);
		playerData.remove(item);
		playerData.remove(item); // no duplicate queueing

		List<GameItemData> updates = playerData.collectUpdates();
		assertEquals(1, updates.size());
		assertTrue(playerData.collectUpdates().isEmpty());
	}

	@Test
	void removeFlagsDestroyAndDropsFromMap() {
		PlayerData playerData = new PlayerData();

		GameItem item = new GameItem("manta_1");
		seed(playerData, item);
		playerData.remove(item);

		List<GameItemData> updates = playerData.collectUpdates();
		assertEquals(1, updates.size());
		GameItemData data = updates.get(0);
		assertEquals("manta_1", data.getId());
		assertEquals(ItemType.unknown, data.getType());
		assertTrue(data.isDestroy());

		// drained: second collect is empty and the item is gone from the map
		assertTrue(playerData.collectUpdates().isEmpty());
		assertTrue(playerData.getAllItems().isEmpty());
	}

	@Test
	void removeTwiceQueuesDestroyOnce() {
		PlayerData playerData = new PlayerData();
		GameItem item = new GameItem("walrus_2");
		seed(playerData, item);

		playerData.remove(item);
		playerData.remove(item);

		List<GameItemData> updates = playerData.collectUpdates();
		assertEquals(1, updates.size());
		assertTrue(updates.get(0).isDestroy());
	}

	@Test
	void allItemsSnapshotsAreCopies() {
		PlayerData playerData = new PlayerData();
		GameItem item = new GameItem("carrier");
		seed(playerData, item);

		List<GameItemData> first = playerData.getAllItems();
		assertEquals(1, first.size());
		assertNotSame(first.get(0), playerData.getAllItems().get(0));
	}

	/**
	 * Insert an item directly into the private map. A plain GameItem has no
	 * control, so PlayerData.update() would only register it without a
	 * meaningful diff; seeding keeps the test independent of Bullet.
	 */
	private void seed(PlayerData playerData, GameItem item) {
		try {
			var field = PlayerData.class.getDeclaredField("itemDatas");
			field.setAccessible(true);
			@SuppressWarnings("unchecked")
			var map = (java.util.Map<String, GameItemData>) field.get(playerData);
			map.put(item.getName(), new GameItemData(item.getName(), ItemType.unknown));
		} catch (ReflectiveOperationException e) {
			throw new IllegalStateException(e);
		}
	}
}