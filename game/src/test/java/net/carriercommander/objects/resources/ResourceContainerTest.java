package net.carriercommander.objects.resources;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Weight-limit semantics of {@link ResourceContainer} and lookup behaviour of
 * {@link ResourceManager} (ENG-1).
 */
class ResourceContainerTest {

	@Test
	void defaultWeightLimitIsApplied() {
		ResourceContainer container = new ResourceContainer(new Manta(), 3);
		assertEquals(10000, container.getWeightLimit());
		assertEquals(3, container.getAmount());
	}

	@Test
	void addAccumulates() {
		ResourceContainer container = new ResourceContainer(new Walrus(), 2);
		container.add(3);
		assertEquals(5, container.getAmount());
	}

	@Test
	void addClampsAtZero() {
		ResourceContainer container = new ResourceContainer(new Walrus(), 1);
		container.add(-5); // amount stays 0, no overflow
		assertEquals(0, container.getAmount());
	}

	@Test
	void addCapsAtWeightLimit() {
		ResourceContainer container = new ResourceContainer(new Manta(), 0, 1000);
		container.add(1000); // well beyond the limit
		assertTrue(container.getAmount() * container.getItem().getWeight() <= container.getWeightLimit());
	}

	@Test
	void managerAddCreatesContainerOnce() {
		ResourceManager manager = new ResourceManager();
		manager.add(Manta.class, 4);
		manager.add(Manta.class, 6);

		assertEquals(1, manager.getContainers().size());
		assertEquals(10, manager.getAmount(Manta.class));
	}

	@Test
	void managerTracksUnknownResourcesAsZero() {
		ResourceManager manager = new ResourceManager();
		assertEquals(0, manager.getAmount(Walrus.class));
	}

	@Test
	void managerKeepsSeparateContainersPerResource() {
		ResourceManager manager = new ResourceManager();
		manager.add(Manta.class, 2);
		manager.add(Walrus.class, 3);

		assertEquals(2, manager.getContainers().size());
		assertEquals(2, manager.getAmount(Manta.class));
		assertEquals(3, manager.getAmount(Walrus.class));
	}
}
