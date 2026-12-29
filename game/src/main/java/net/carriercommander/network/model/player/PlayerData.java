/*
 * Copyright (c) 2015, Michael Neuweiler
 * All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions are met:
 *
 * * Redistributions of source code must retain the above copyright notice, this
 *   list of conditions and the following disclaimer.
 *
 * * Redistributions in binary form must reproduce the above copyright notice,
 *   this list of conditions and the following disclaimer in the documentation
 *   and/or other materials provided with the distribution.
 *
 * * Neither the name of CarrierCommander nor the names of its
 *   contributors may be used to endorse or promote products derived from
 *   this software without specific prior written permission.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS"
 * AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE
 * IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE
 * DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT HOLDER OR CONTRIBUTORS BE LIABLE
 * FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR CONSEQUENTIAL
 * DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR
 * SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER
 * CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY,
 * OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE
 * OF THIS SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 *
 */

package net.carriercommander.network.model.player;

import com.jme3.bullet.objects.PhysicsRigidBody;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import net.carriercommander.objects.Carrier;
import net.carriercommander.objects.GameItem;
import net.carriercommander.objects.Manta;
import net.carriercommander.objects.Missile;
import net.carriercommander.objects.Projectile;
import net.carriercommander.objects.SupplyDrone;
import net.carriercommander.objects.Walrus;
import net.carriercommander.objects.resources.ResourceContainer;
import net.carriercommander.objects.resources.ResourceItem;
import net.carriercommander.objects.resources.ResourceManager;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/**
 * Object holding all the necessary data required to transfer the state of a
 * player's items between client and server.
 *
 * <p>Thread safety: {@link #update(GameItem)} and {@link #remove(GameItem)}
 * are called from the update thread (via {@code StateNetworkClient.update})
 * and from {@code Player.addItem/removeItem} (which may run on any thread
 * because of scene-graph enqueues), while {@link #getAllItems()} may be
 * called from the network thread when a new player announces itself. The item
 * map is therefore a {@link ConcurrentHashMap} and {@link #collectUpdates()}
 * returns a drained snapshot so the outgoing message never shares mutable
 * state with the next sampling round.</p>
 *
 * @author Michael Neuweiler
 */
public class PlayerData {

        private volatile int id;
        private final Map<String, GameItemData> itemDatas = new ConcurrentHashMap<>();
        private final Vector3f tmpVec = new Vector3f(); // temporary storage to reduce object creation/destruction
        private final Quaternion tmpQuat = new Quaternion(); // temporary storage to reduce object creation/destruction
        private final List<GameItemData> updatedItems = new ArrayList<>();

        public PlayerData() {
        }

        /**
         * Snapshot of all known items, safe to hand to the serializer on
         * another thread (each entry is copied).
         */
        public List<GameItemData> getAllItems() {
                List<GameItemData> all = new ArrayList<>(itemDatas.size());
                itemDatas.values().forEach(data -> {
                        synchronized (data) {
                                all.add(data.copy());
                        }
                });
                return all;
        }

        /**
         * Sample the current state of an item and queue it for sending if it
         * changed. Called once per network tick for every item of the local
         * player.
         */
        public void update(GameItem item) {
                GameItemData itemData = itemDatas.get(item.getName());
                if (itemData == null) {
                        itemData = new GameItemData(item.getName(), getItemType(item));
                        GameItemData previous = itemDatas.putIfAbsent(item.getName(), itemData);
                        if (previous != null) {
                                itemData = previous;
                        }
                }

                PhysicsRigidBody control = item.getControl();
                if (control != null) {
                        boolean add;
                        synchronized (itemData) {
                                add = itemData.setLocation(control.getPhysicsLocation(tmpVec));
                                add |= itemData.setRotation(control.getPhysicsRotation(tmpQuat));
                                add |= itemData.setVelocity(control.getLinearVelocity(tmpVec));
                        }
                        if (add) {
                                queueUpdated(itemData);
                        }
                }
        }

        /**
         * Flag an item for destruction; the destroy entry is sent once and the
         * item dropped from the local map afterwards.
         */
        public void remove(GameItem item) {
                GameItemData itemData = itemDatas.get(item.getName());
                if (itemData == null) {
                        return;
                }
                boolean firstTime;
                synchronized (itemData) {
                        firstTime = !itemData.isDestroy();
                        itemData.setDestroy(true);
                }
                if (firstTime) {
                        queueUpdated(itemData);
                }
        }

        /**
         * Drain everything that changed since the last tick. Destroyed items
         * are dropped from the local map once queued for the wire.
         */
        public List<GameItemData> collectUpdates() {
                List<GameItemData> updates;
                synchronized (this) {
                        if (updatedItems.isEmpty()) {
                                return List.of();
                        }
                        updates = new ArrayList<>(updatedItems);
                        updatedItems.clear();
                }
                updates.stream().filter(GameItemData::isDestroy).forEach(data -> itemDatas.remove(data.getId(), data));
                return updates;
        }

        private void queueUpdated(GameItemData itemData) {
                synchronized (this) {
                        if (!updatedItems.contains(itemData)) {
                                updatedItems.add(itemData);
                        }
                }
        }

	/**
	 * Full snapshot of everything this player replicates: id, stockpile and
	 * all live items. Used for the NET-8 world snapshots handed to late
	 * joiners.
	 */
	public PlayerState snapshot(int playerId) {
		PlayerState state = new PlayerState();
		state.setPlayerId(playerId);
		state.setResources(collectResources());
		state.setItems(getAllItems());
		return state;
	}

	/**
	 * Adopt the items of a snapshot as the local view of one remote player:
	 * items missing locally are created as fresh copies, entries flagged
	 * destroy are dropped again.
	 */
	public void applySnapshot(List<GameItemData> items) {
		for (GameItemData data : items) {
			if (data.isDestroy()) {
				itemDatas.remove(data.getId());
				continue;
			}
			GameItemData existing = itemDatas.get(data.getId());
			if (existing == null) {
				itemDatas.put(data.getId(), data.copy());
			} else {
				synchronized (existing) {
					existing.setLocation(data.getLocation());
					existing.setRotation(data.getRotation());
					existing.setVelocity(data.getVelocity());
				}
			}
		}
	}

	/**
	 * Replace the stockpile of the local player from a snapshot. Containers
	 * whose resource class is unknown on this side are skipped.
	 */
	public void applyResources(List<ResourceContainerData> resources) {
		ResourceManager manager = new ResourceManager();
		for (ResourceContainerData data : resources) {
			ResourceItem item = data.instantiate();
			if (item == null) {
				continue;
			}
			manager.addContainer(new ResourceContainer(item, data.getAmount(), data.getWeightLimit()));
		}
		this.resourceManager = manager;
	}

	private List<ResourceContainerData> collectResources() {
		if (resourceManager == null) {
			return new ArrayList<>();
		}
		return resourceManager.getContainers().stream()
				.map(container -> new ResourceContainerData(container.getItem(), container.getAmount(), container.getWeightLimit()))
				.collect(Collectors.toCollection(ArrayList::new));
	}

	/** Stockpile of the local player, replicated with the snapshot. */
	public ResourceManager getResourceManager() {
		return resourceManager;
	}

	public void setResourceManager(ResourceManager resourceManager) {
		this.resourceManager = resourceManager;
	}

	private ResourceManager resourceManager;

	private ItemType getItemType(GameItem item) {
                if (item instanceof Carrier) {
                        return ItemType.carrier;
                }
                if (item instanceof Walrus) {
                        return ItemType.walrus;
                }
                if (item instanceof Manta) {
                        return ItemType.manta;
                }
                if (item instanceof Missile) {
                        return ItemType.missile;
                }
                if (item instanceof Projectile) {
                        return ItemType.projectile;
                }
                if (item instanceof SupplyDrone) {
                        return ItemType.supplyDrone;
                }
                return ItemType.unknown;
        }

        public int getId() {
                return id;
        }

        public void setId(int id) {
                this.id = id;
        }
}
