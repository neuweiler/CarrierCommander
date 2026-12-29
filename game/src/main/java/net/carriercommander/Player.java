package net.carriercommander;

import com.jme3.app.SimpleApplication;
import com.jme3.bullet.BulletAppState;
import com.jme3.scene.Node;
import net.carriercommander.control.BaseControl;
import net.carriercommander.objects.GameItem;
import net.carriercommander.objects.resources.ResourceManager;

import java.util.Collection;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * Container to store the GameItem and Controls of a player's items.
 *
 * <p>Items are added/removed both from the update thread (local gameplay) and
 * from the network thread (remote players via {@code SceneManager}), so the
 * item map is concurrent.</p>
 */
public class Player {

	private final int id;
	private final Map<String, GameItem> items = new ConcurrentHashMap<>();
	private final SimpleApplication app;
	private ResourceManager resourceManager = new ResourceManager(); // stockpile items
	/**
	 * Called from {@link #removeItem(GameItem)} so the replication layer can
	 * flag the destroyed item for the wire (set by the network state, null
	 * when no networking is active).
	 */
	private Consumer<GameItem> itemRemovedListener;

	public Player(SimpleApplication app, int id) {
		this.app = app;
		this.id = id;
	}

	public void setItemRemovedListener(Consumer<GameItem> itemRemovedListener) {
		this.itemRemovedListener = itemRemovedListener;
	}

	public Consumer<GameItem> getItemRemovedListener() {
		return itemRemovedListener;
	}

	public int getId() {
		return id;
	}

	public void addItem(GameItem gameItem) {
		addItem(gameItem, app.getRootNode());
	}

	public void addItem(GameItem gameItem, Node parent) {
		items.put(gameItem.getName(), gameItem);

		gameItem.getControl(BaseControl.class).setPlayer(this);

		app.enqueue(() -> {
			parent.attachChild(gameItem);
			BulletAppState bulletAppState = app.getStateManager().getState(BulletAppState.class);
			bulletAppState.getPhysicsSpace().addAll(gameItem);
		});
	}

	public void removeItem(GameItem gameItem) {
		items.remove(gameItem.getName());
		if (itemRemovedListener != null) {
			itemRemovedListener.accept(gameItem);
		}

		app.enqueue(() -> {
			BulletAppState bulletAppState = app.getStateManager().getState(BulletAppState.class);
			if (bulletAppState != null && bulletAppState.getPhysicsSpace() != null) {
				bulletAppState.getPhysicsSpace().removeAll(gameItem);
			}
			gameItem.removeFromParent();
			gameItem.destroy();
		});
	}

	public GameItem getItem(String name) {
		return items.get(name);
	}

	public Collection<GameItem> getItems() {
		return items.values();
	}

	public ResourceManager getResourceManager() {
		return resourceManager;
	}
}
