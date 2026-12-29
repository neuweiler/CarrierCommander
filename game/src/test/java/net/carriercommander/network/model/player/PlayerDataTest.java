package net.carriercommander.network.model.player;

import net.carriercommander.objects.GameItem;
import net.carriercommander.objects.resources.Manta;
import net.carriercommander.objects.resources.ResourceContainer;
import net.carriercommander.objects.resources.ResourceItem;
import net.carriercommander.objects.resources.ResourceManager;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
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

	@Test
	void snapshotCarriesPlayerIdResourcesAndItems() {
		PlayerData playerData = new PlayerData();
		playerData.setId(7);
		GameItem item = new GameItem("carrier");
		seed(playerData, item);

		ResourceManager manager = new ResourceManager();
		manager.addContainer(new ResourceContainer(new Manta(), 3));
		playerData.setResourceManager(manager);

		PlayerState state = playerData.snapshot(7);

		assertEquals(7, state.getPlayerId());
		assertEquals(1, state.getItems().size());
		assertEquals("carrier", state.getItems().get(0).getId());
		assertEquals(1, state.getResources().size());
		assertEquals("Manta", state.getResources().get(0).getItemClass());
		assertEquals(3, state.getResources().get(0).getAmount());
	}

	@Test
	void snapshotWithoutResourcesYieldsEmptyList() {
		PlayerData playerData = new PlayerData();
		PlayerState state = playerData.snapshot(1);
		assertEquals(1, state.getPlayerId());
		assertTrue(state.getItems().isEmpty());
		assertTrue(state.getResources().isEmpty());
	}

	@Test
	void applyResourcesRoundTripsContainers() {
		ResourceContainerData data = new ResourceContainerData(new Manta(), 5, 10000);

		PlayerData playerData = new PlayerData();
		playerData.applyResources(List.of(data));

		ResourceManager manager = playerData.getResourceManager();
		assertEquals(1, manager.getContainers().size());
		ResourceContainer container = manager.getContainers().get(0);
		assertEquals("Manta", container.getItem().getClass().getSimpleName());
		assertEquals(5, container.getAmount());
		assertEquals(10000, container.getWeightLimit());
	}

	@Test
	void applyResourcesSkipsUnknownClasses() {
		ResourceContainerData data = new ResourceContainerData(new Manta(), 5, 10000);
		ResourceContainerData unknown = new ResourceContainerData("NoSuchResource", 2, 500);

		PlayerData playerData = new PlayerData();
		playerData.applyResources(List.of(data, unknown));

		assertEquals(1, playerData.getResourceManager().getContainers().size());
	}

	@Test
	void applySnapshotAddsRemovesAndUpdatesItems() {
		PlayerData playerData = new PlayerData();
		seed(playerData, new GameItem("carrier"));

		GameItemData existing = new GameItemData("carrier", ItemType.carrier);
		existing.setLocation(new com.jme3.math.Vector3f(10, 0, 20));
		GameItemData fresh = new GameItemData("manta_1", ItemType.manta);
		GameItemData gone = new GameItemData("walrus_1", ItemType.walrus);
		gone.setDestroy(true);

		playerData.applySnapshot(List.of(existing, fresh, gone));

		List<GameItemData> all = playerData.getAllItems();
		assertEquals(2, all.size());
		GameItemData carrier = all.stream().filter(d -> d.getId().equals("carrier")).findFirst().orElseThrow();
		assertEquals(10f, carrier.getLocation().getX());
		assertTrue(all.stream().anyMatch(d -> d.getId().equals("manta_1")));
	}

	@Test
	void resourceContainerDataInstantiatesKnownResources() {
		ResourceContainerData data = new ResourceContainerData(new Manta(), 1, 10000);
		ResourceItem item = data.instantiate();
		assertEquals("Manta", item.getClass().getSimpleName());

		ResourceContainerData unknown = new ResourceContainerData("NoSuchResource", 1, 10000);
		assertNull(unknown.instantiate());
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
