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

package net.carriercommander.network.host;

import com.jme3.math.Vector3f;
import com.jme3.network.HostedConnection;
import com.jme3.network.Server;
import net.carriercommander.network.messages.MessageGameStart;
import net.carriercommander.network.messages.MessageInitPlayer;
import net.carriercommander.network.messages.MessagePlayerAdded;
import net.carriercommander.network.messages.MessagePlayerRemoved;
import net.carriercommander.network.model.config.GameConfig;
import net.carriercommander.network.model.config.GameType;
import net.carriercommander.network.model.config.PlayerConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Authoritative game session on the host: tracks connected players, assigns
 * start positions from the selected {@link GameType} and starts the game once
 * all expected players have signalled ready.
 *
 * <p>All methods may be called from the jme3 networking threads, so the
 * internal state is a {@link ConcurrentHashMap}.</p>
 */
public class SessionManager {

        private static final Logger logger = LoggerFactory.getLogger(SessionManager.class);

        /** fallback start positions used while no game type defines player configs */
        private static final Vector3f FALLBACK_START = new Vector3f(300, 0, 1700);
        private static final float FALLBACK_SPACING = 300;

        private final Server server;
        private final GameConfig gameConfig;
        private final GameType gameType;
        private final int minimumPlayers;

        private final Map<Integer, SessionPlayer> players = new ConcurrentHashMap<>();
        /** slot -> player id of everyone holding a start slot (ready or not) */
        private final Map<Integer, Integer> slots = new ConcurrentHashMap<>();
        private volatile boolean started = false;

        public SessionManager(Server server, GameConfig gameConfig, GameType gameType, int minimumPlayers) {
                this.server = server;
                this.gameConfig = gameConfig;
                this.gameType = gameType;
                this.minimumPlayers = Math.max(minimumPlayers, 1);
        }

        /** Called when a new connection is established. Sends the player its init data. */
        public void playerConnected(HostedConnection connection) {
                int id = connection.getId();
                players.put(id, new SessionPlayer(id));
                logger.info("session: player {} connected ({} players in session)", id, players.size());
                connection.send(new MessagePlayerAdded(id));
                connection.send(buildInitMessage(id, connection));
        }

        /** Called when a connection is lost. */
        public void playerDisconnected(int id) {
                players.remove(id);
                slots.values().removeIf(playerId -> playerId == id);
                logger.info("session: player {} disconnected", id);
                server.broadcast(new MessagePlayerRemoved(id));
        }

        /**
         * A client finished initializing its scene and is ready to play.
         * Broadcasts the game start to everybody once the threshold is reached.
         */
        public void playerReady(int id) {
                SessionPlayer player = players.get(id);
                if (player != null) {
                        player.setReady(true);
                }
                long ready = players.values().stream().filter(SessionPlayer::isReady).count();
                if (!started && ready >= minimumPlayers) {
                        started = true;
                        logger.info("session: {} of {} players ready - starting game", ready, players.size());
                        server.broadcast(new MessageGameStart(gameType == null ? null : gameType.getName()));
                }
        }

        public boolean isStarted() {
                return started;
        }

        public List<SessionPlayer> getPlayers() {
                List<SessionPlayer> list = new ArrayList<>(players.values());
                list.sort((a, b) -> Integer.compare(a.getId(), b.getId()));
                return Collections.unmodifiableList(list);
        }

        /**
         * Build the init message for a player: islands and supply connections from the
         * game config, and a start position/heading derived from the game type's
         * player configs (matched by player slot order) or a fallback line formation.
         */
        private MessageInitPlayer buildInitMessage(int id, HostedConnection connection) {
                List<PlayerConfig> playerConfigs = (gameType != null && gameType.getPlayer() != null)
                                ? gameType.getPlayer()
                                : List.of();

                // assign the lowest free slot to this player
                int slot = 0;
                while (slots.containsKey(slot)) {
                        slot++;
                }

                Vector3f startPosition = FALLBACK_START.clone();
                if (slot < playerConfigs.size()) {
                        PlayerConfig config = playerConfigs.get(slot);
                        startPosition = new Vector3f(config.getX(), 0, config.getZ());
                } else {
                        startPosition.setZ(FALLBACK_START.getZ() - slot * FALLBACK_SPACING);
                }

                SessionPlayer player = players.get(id);
                if (player != null) {
                        player.setSlot(slot);
                }
                slots.put(slot, id);

                return new MessageInitPlayer(startPosition, gameConfig.getIslands(), gameConfig.getConnections(), slot);
        }

        /** Snapshot of a connected player for lobby/status display. */
        public static class SessionPlayer {
                private final int id;
                private volatile boolean ready;
                private volatile int slot = -1;

                public SessionPlayer(int id) {
                        this.id = id;
                }

                public int getId() {
                        return id;
                }

                public boolean isReady() {
                        return ready;
                }

                public void setReady(boolean ready) {
                        this.ready = ready;
                }

                public int getSlot() {
                        return slot;
                }

                public void setSlot(int slot) {
                        this.slot = slot;
                }
        }
}