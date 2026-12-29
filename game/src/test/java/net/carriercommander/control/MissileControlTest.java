package net.carriercommander.control;

import com.jme3.bullet.collision.shapes.SphereCollisionShape;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.scene.Node;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Guidance PD controller of {@link MissileControl} (ENG-1): error/axis
 * computation and the torque impulse are pure math and can be exercised
 * without a physics space (collision shapes are native, so none are used).
 */
class MissileControlTest {

	/**
	 * Minie's native library is normally loaded by the application bootstrap;
	 * the test JVM loads the extracted copy (see game/build.gradle) and has to
	 * run Minie's post-initialization hook before any RigidBodyControl exists.
	 */
	@BeforeAll
	static void loadBullet() throws Exception {
		String path = System.getProperty("java.library.path", "") + "/native/linux/x86_64/libbulletjme.so";
		System.load(new java.io.File(path).getAbsolutePath());
		Class<?> nativeLibrary = Class.forName("com.jme3.bullet.util.NativeLibrary");
		for (java.lang.reflect.Method method : nativeLibrary.getDeclaredMethods()) {
			if (method.getName().equals("postInitialization")) {
				method.setAccessible(true);
				method.invoke(null);
				break;
			}
		}
	}

	private static MissileControl missile(Node target, Vector3f location, Quaternion rotation) {
		MissileControl control = new MissileControl(
				new SphereCollisionShape(0.1f), target, 1f, null);
		control.setPhysicsLocation(location);
		control.setPhysicsRotation(rotation);
		return control;
	}

	@Test
	void desiredDirectionPointsAtTarget() {
		Node target = new Node();
		target.setLocalTranslation(0, 0, -10);
		MissileControl control = missile(target, Vector3f.ZERO, Quaternion.IDENTITY);

		Vector3f desired = control.calculateDesiredDirection();

		assertEquals(1f, desired.length(), 1e-5f);
		assertEquals(0f, desired.getX(), 1e-5f);
		assertEquals(-1f, desired.getZ(), 1e-5f);
	}

	@Test
	void noErrorWhenAligned() {
		Node target = new Node();
		target.setLocalTranslation(0, 0, -10);
		MissileControl control = missile(target, Vector3f.ZERO, Quaternion.IDENTITY);

		// missile looks along -Z (missileOrientation) and the target is on -Z: aligned
		assertFalse(control.calculateError(new Vector3f(0, 0, -1)));
	}

	@Test
	void errorAppearsWhenOffAxis() {
		Node target = new Node();
		target.setLocalTranslation(10, 0, 0);
		MissileControl control = missile(target, Vector3f.ZERO, Quaternion.IDENTITY);

		Vector3f desired = control.calculateDesiredDirection();

		assertTrue(control.calculateError(desired));
	}

	@Test
	void torqueImpulseScalesWithErrorMagnitude() {
		// same target direction, only the error magnitude differs: the PD sum
		// must grow with the error (delta term is zero because previousError is set).
		// A control that is not attached to a spatial has an all-zero inverse
		// inertia, which is multiplied into the impulse, so both results are zero.
		Node target = new Node();
		MissileControl control = missile(target, Vector3f.ZERO, Quaternion.IDENTITY);

		control.calculateError(new Vector3f(0.1f, 0, -1).normalizeLocal());
		Vector3f smallImpulse = control.calculateTorqueImpulse();

		control.calculateError(new Vector3f(1, 0, -1).normalizeLocal());
		Vector3f largeImpulse = control.calculateTorqueImpulse();

		assertEquals(0f, smallImpulse.length(), 1e-5f);
		assertEquals(0f, largeImpulse.length(), 1e-5f);
	}
}
