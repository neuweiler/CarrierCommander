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

package net.carriercommander.network.client;

import com.jme3.app.SimpleApplication;
import com.jme3.bullet.BulletAppState;
import com.jme3.bullet.collision.shapes.CollisionShape;
import com.jme3.bullet.objects.PhysicsRigidBody;
import com.jme3.math.Vector3f;
import com.jme3.scene.Spatial;
import net.carriercommander.Player;
import net.carriercommander.control.BaseControl;
import net.carriercommander.network.NetworkConstants;
import net.carriercommander.network.model.config.Island;
import net.carriercommander.network.model.player.GameItemData;
import net.carriercommander.network.model.player.ItemType;
import net.carriercommander.network.model.player.PlayerState;
import net.carriercommander.objects.Carrier;
import net.carriercommander.objects.GameItem;
import net.carriercommander.objects.Manta;
import net.carriercommander.objects.Missile;
import net.carriercommander.objects.Projectile;
import net.carriercommander.objects.SupplyDrone;
import net.carriercommander.objects.Walrus;
import net.carriercommander.ui.menu.StateLoadGame;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Collection;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Manages the scene by adding, updating and removing remote player game items.
 *
 * <p>Messages arrive on the network thread and are applied via
 * {@code app.enqueue} on the update thread. Between updates remote items are
 * dead-reckoned with their last known velocity so they move smoothly instead
 * of teleporting; items whose owner disappeared without sending a removal are
 * cleaned up after a timeout.</p>
 */
public class SceneManager {

        private static final Logger logger = LoggerFactory.getLogger(SceneManager.class);

        private final Map<Integer, Player> players = new ConcurrentHashMap<>();
        private final Map<String, RemoteItem> remoteItems = new ConcurrentHashMap<>();
        private final SimpleApplication app;
        private int myPlayerId = -1;
        private volatile boolean gameStarted = false;
        private volatile boolean sceneLoaded = false;
        private Vector3f startPosition = Vector3f.ZERO.clone();
        private List<Island> islands = List.of();
        private List<List<String>> connections = List.of();
        private float time = 0;

        public SceneManager(SimpleApplication app) {
                this.app = app;
        }

        public void setMyPlayerId(int myPlayerId) {
                this.myPlayerId = myPlayerId;
        }

        /**
         * Called when the host's init data arrives: remember where to start
         * and which islands to build. The scene is only attached once the game
         * actually starts, so the local player uses the player id the host
         * assigned during the handshake.
         */
        public void init(Vector3f startPosition, List<Island> islands, List<List<String>> connections) {
                this.startPosition = startPosition;
                this.islands = islands;
                this.connections = connections;
        }

        /** Attach the game scene; called once the game starts. */
        private void attachScene() {
                if (sceneLoaded) {
                        return;
                }
                sceneLoaded = true;
                app.enqueue(() -> {
                        app.getStateManager().attach(new StateLoadGame(startPosition, islands, connections, myPlayerId));
                        return null;
                });
        }

        /** Host broadcast MessageGameStart: the session is live. */
        public void gameStarted() {
                gameStarted = true;
                attachScene();
        }

        public boolean isGameStarted() {
                return gameStarted;
        }

        public Player addPlayer(int id) {
                if (myPlayerId == id) {
                        return null;
                }
                logger.info("adding new player {}", id);
                Player player = new Player(app, id);
                players.put(id, player);
                return player;
        }

        /**
         * Remove a remote player's objects from the scene.
         *
         * @param id of the player
         */
        public void removePlayer(int id) {
                if (myPlayerId == id) {
                        return;
                }
                Player player = players.remove(id);
                if (player != null) {
                        String prefix = id + "_";
                        remoteItems.keySet().removeIf(name -> name.startsWith(prefix));
                        app.enqueue(() -> {
                                player.getItems().forEach(this::removeItem);
                                return null;
                        });
                }
        }

        public void updatePlayer(int playerId, Collection<GameItemData> data) {
                if (myPlayerId == playerId || data == null || data.isEmpty()) {
                        return;
                }
                Player player = players.get(playerId);
                if (player == null) {
                        logger.info("received data from unknown remote player {}, creating it", playerId);
                        player = addPlayer(playerId);
                        if (player == null) {
                                return;
                        }
                }
                Player finalPlayer = player;
                List<GameItemData> snapshot = List.copyOf(data);
                app.enqueue(() -> {
                        snapshot.forEach(gameItemData -> updateItem(finalPlayer, gameItemData));
                        return null;
                });
        }

        /**
         * Apply a full world snapshot from the host (NET-8): every other
         * player's items are created or repositioned so a client which joins
         * a running game sees the whole world at once.
         */
        public void applyPlayerStates(List<PlayerState> playerStates) {
                if (playerStates == null) {
                        return;
                }
                app.enqueue(() -> {
                        for (PlayerState playerState : playerStates) {
                                int playerId = playerState.getPlayerId();
                                if (playerId == myPlayerId) {
                                        continue;
                                }
                                Player player = players.get(playerId);
                                if (player == null) {
                                        player = addPlayer(playerId);
                                }
                                if (player == null) {
                                        continue;
                                }
                                Player finalPlayer = player;
                                playerState.getItems().forEach(gameItemData -> updateItem(finalPlayer, gameItemData));
                        }
                        return null;
                });
        }

        /**
         * Per-frame tick on the update thread: dead-reckon remote items and
         * evict ghosts whose owner stopped reporting.
         *
         * @param tpf frame time in seconds, accumulated internally into an
         *            application clock for update-age comparisons
         */
        public void update(float tpf) {
                time += tpf;
                if (remoteItems.isEmpty()) {
                        return;
                }
                Iterator<Map.Entry<String, RemoteItem>> iterator = remoteItems.entrySet().iterator();
                while (iterator.hasNext()) {
                        RemoteItem remoteItem = iterator.next().getValue();
                        GameItem item = remoteItem.getItem();
                        if (item.getControl() == null || item.getParent() == null) {
                                iterator.remove();
                                continue;
                        }
                        if (time - remoteItem.getLastUpdateTime() > NetworkConstants.ITEM_GHOST_TIMEOUT) {
                                logger.warn("remote item {} not updated for {}s - removing ghost", item.getName(), NetworkConstants.ITEM_GHOST_TIMEOUT);
                                iterator.remove();
                                removeItem(item);
                                continue;
                        }
                        // dead-reckon between server updates for smooth motion;
                        // extrapolation is capped at the item's own last speed
                        remoteItem.deadReckon(time, remoteItem.getLastVelocity().length());
                        item.getControl().setPhysicsLocation(remoteItem.getLastLocation());
                }
        }

        private void updateItem(Player player, GameItemData gameItemData) {
                String itemName = player.getId() + "_" + gameItemData.getId();
                RemoteItem remoteItem = remoteItems.get(itemName);

                if (gameItemData.isDestroy()) {
                        remoteItems.remove(itemName);
                        if (remoteItem != null) {
                                removeItem(remoteItem.getItem());
                        }
                        return;
                }

                if (remoteItem == null) {
                        GameItem gameItem = createItem(itemName, gameItemData.getType());
                        if (gameItem == null) {
                                return;
                        }
                        player.addItem(gameItem);
                        remoteItem = new RemoteItem(gameItem);
                        remoteItems.put(itemName, remoteItem);
                }

                PhysicsRigidBody control = remoteItem.getItem().getControl();
                if (control != null) {
                        control.setPhysicsLocation(gameItemData.getLocation());
                        control.setPhysicsRotation(gameItemData.getRotation());
                        control.setLinearVelocity(gameItemData.getVelocity());
                        remoteItem.update(time, gameItemData.getLocation(), gameItemData.getVelocity());
                }
        }

        private void removeItem(GameItem gameItem) {
                BulletAppState bulletAppState = app.getStateManager().getState(BulletAppState.class);
                if (bulletAppState != null && bulletAppState.getPhysicsSpace() != null) {
                        bulletAppState.getPhysicsSpace().removeAll(gameItem);
                }
                gameItem.removeFromParent();
                gameItem.destroy();
        }

        private GameItem createItem(String itemName, ItemType type) {
                switch (type) {
                        case carrier:
                                return createGameItem(itemName,
                                                Carrier.loadModel(app.getAssetManager()),
                                                createControl(Carrier.createCollisionShape(), Carrier.MASS));
                        case manta:
                                return createGameItem(itemName,
                                                Manta.loadModel(app.getAssetManager()),
                                                createControl(Manta.createCollisionShape(), Manta.MASS));
                        case walrus:
                                return createGameItem(itemName,
                                                Walrus.loadModel(app.getAssetManager()),
                                                createControl(Walrus.createCollisionShape(), Walrus.MASS));
                        case missile:
                                return createGameItem(itemName,
                                                Missile.loadModel(app.getAssetManager()),
                                                createControl(Missile.createCollisionShape(), Missile.MASS));
                        case projectile:
                                return createGameItem(itemName,
                                                Projectile.loadModel(app.getAssetManager()),
                                                createControl(Projectile.createCollisionShape(), Projectile.MASS));
                        case supplyDrone:
                                return createGameItem(itemName,
                                                SupplyDrone.loadModel(app.getAssetManager()),
                                                createControl(SupplyDrone.createCollisionShape(), SupplyDrone.MASS));
                }
                logger.error("cannot create remote game item {}", type);
                return null;
        }

        private GameItem createGameItem(String itemName, Spatial spatial, BaseControl control) {
                GameItem item = new GameItem(itemName);
                item.attachChild(spatial);
                item.addControl(control);
                return item;
        }

        private BaseControl createControl(CollisionShape collisionShape, float mass) {
                BaseControl control = new BaseControl(collisionShape, mass);
                control.setKinematicSpatial(true);
                control.setGravity(Vector3f.ZERO);
                return control;
        }
}
