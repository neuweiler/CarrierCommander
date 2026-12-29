package net.carriercommander.network.model.player;

import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GameItemDataTest {

	@Test
	void setLocationFlagsChange() {
		GameItemData data = new GameItemData("carrier", ItemType.carrier);

		// first set from zero always counts as a change
		assertTrue(data.setLocation(new Vector3f(1, 2, 3)));
		// identical value again -> no change (dirty-flag optimization)
		assertFalse(data.setLocation(new Vector3f(1, 2, 3)));
		assertTrue(data.setLocation(new Vector3f(1, 2, 4)));
	}

	@Test
	void setRotationFlagsChange() {
		GameItemData data = new GameItemData("manta_1", ItemType.manta);

		// initial rotation is all zeros; any non-zero rotation counts as a change
		Quaternion rotated = new Quaternion().fromAngleAxis(0.5f, Vector3f.UNIT_Y);
		assertTrue(data.setRotation(rotated));
		assertFalse(data.setRotation(new Quaternion().fromAngleAxis(0.5f, Vector3f.UNIT_Y)));
		Quaternion other = new Quaternion().fromAngleAxis(1.0f, Vector3f.UNIT_X);
		assertTrue(data.setRotation(other));
	}

	@Test
	void setVelocityFlagsChange() {
		GameItemData data = new GameItemData("walrus_1", ItemType.walrus);

		assertTrue(data.setVelocity(new Vector3f(10, 0, 0)));
		assertFalse(data.setVelocity(new Vector3f(10, 0, 0)));
		assertTrue(data.setVelocity(new Vector3f(0, 0, 0)));
	}

	@Test
	void copyIsIndependentDeepCopy() {
		GameItemData data = new GameItemData("carrier", ItemType.carrier);
		data.setLocation(new Vector3f(1, 2, 3));
		data.setRotation(new Quaternion().fromAngleAxis(1f, Vector3f.UNIT_Y));
		data.setVelocity(new Vector3f(4, 5, 6));
		data.setDestroy(true);

		GameItemData copy = data.copy();

		assertNotSame(data, copy);
		assertEquals(data.getLocation(), copy.getLocation());
		assertEquals(data.getRotation(), copy.getRotation());
		assertEquals(data.getVelocity(), copy.getVelocity());
		assertTrue(copy.isDestroy());

		// mutating the original must not leak into the copy
		data.setLocation(new Vector3f(9, 9, 9));
		data.setRotation(Quaternion.ZERO);
		data.setVelocity(new Vector3f(7, 7, 7));
		data.setDestroy(false);

		assertEquals(new Vector3f(1, 2, 3), copy.getLocation());
		assertEquals(new Vector3f(4, 5, 6), copy.getVelocity());
		assertTrue(copy.isDestroy());
		assertFalse(data.isDestroy());
	}
}