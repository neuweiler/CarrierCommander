package net.carriercommander.network.client;

import com.jme3.math.Vector3f;
import net.carriercommander.objects.GameItem;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RemoteItemTest {

	@Test
	void deadReckonAdvancesByVelocityTimesAge() {
		RemoteItem remoteItem = new RemoteItem(new GameItem("carrier"));
		remoteItem.update(10f, new Vector3f(100, 0, 0), new Vector3f(10, 0, 0));

		// 0.5s later the item should have moved 5 units along +x
		Vector3f drift = remoteItem.deadReckon(10.5f, 10f);

		assertEquals(new Vector3f(5, 0, 0), drift);
		assertEquals(new Vector3f(105, 0, 0), remoteItem.getLastLocation());
	}

	@Test
	void deadReckonCapsAtMaxSpeed() {
		RemoteItem remoteItem = new RemoteItem(new GameItem("missile"));
		remoteItem.update(0f, new Vector3f(0, 0, 0), new Vector3f(100, 0, 0));

		// capped to 10 u/s for 1s -> 10 units, not 100
		remoteItem.deadReckon(1f, 10f);

		assertEquals(new Vector3f(10, 0, 0), remoteItem.getLastLocation());
	}

	@Test
	void updateSnapsBackToAuthoritativeLocation() {
		RemoteItem remoteItem = new RemoteItem(new GameItem("manta_1"));
		remoteItem.update(0f, new Vector3f(0, 0, 0), new Vector3f(10, 0, 0));
		remoteItem.deadReckon(1f, 10f);
		assertEquals(new Vector3f(10, 0, 0), remoteItem.getLastLocation());

		// authoritative snapshot arrives with the true position
		remoteItem.update(1f, new Vector3f(11, 0, 0), new Vector3f(10, 0, 0));

		assertEquals(new Vector3f(11, 0, 0), remoteItem.getLastLocation());
		assertEquals(1f, remoteItem.getLastUpdateTime());
		assertTrue(remoteItem.getLastVelocity().equals(new Vector3f(10, 0, 0)));
	}
}