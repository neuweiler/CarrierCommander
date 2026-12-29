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

import com.jme3.network.Server;
import net.carriercommander.network.messages.MessagePlayerUpdate;
import net.carriercommander.network.model.player.GameItemData;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;

/**
 * Relays player item updates from their owner to everybody else and validates
 * that a client only sends data for its own connection.
 */
public class PlayerManager {

        private static final Logger logger = LoggerFactory.getLogger(PlayerManager.class);

        private final Server server;
        private final Set<Integer> knownPlayers = ConcurrentHashMap.newKeySet();
        private BiConsumer<Integer, List<GameItemData>> cache;

        public PlayerManager(Server server) {
                this.server = server;
        }

        public Set<Integer> getKnownPlayers() {
                return Set.copyOf(knownPlayers);
        }

        /**
         * Register a callback invoked with the relayed item data of a player so
         * the session manager can keep its host-side cache fresh and hand late
         * joiners a full world snapshot (NET-8).
         */
        public void setUpdateCacheListener(BiConsumer<Integer, List<GameItemData>> listener) {
                this.cache = listener;
        }

        public void addPlayer(int playerId) {
                knownPlayers.add(playerId);
        }

        public void removePlayer(int playerId) {
                knownPlayers.remove(playerId);
        }

        /**
         * Validate and relay an update. The host is deliberately a relay, not
         * the authority (yet): it checks that the sender owns the connection
         * it claims to be, then broadcasts to everybody except the sender.
         * The relayed payload is also cached per player so the host can hand
         * late joiners a full world snapshot (NET-8).
         */
        public void updatePlayer(int playerId, MessagePlayerUpdate messagePlayerUpdate) {
                if (playerId != messagePlayerUpdate.getPlayerId()) {
                        logger.error("player {} is trying to send data for player {}", playerId, messagePlayerUpdate.getPlayerId());
                        return;
                }
                if (!knownPlayers.contains(playerId)) {
                        logger.warn("update from unknown player {} - registering", playerId);
                        knownPlayers.add(playerId);
                }
                if (messagePlayerUpdate.getItemData() == null || messagePlayerUpdate.getItemData().isEmpty()) {
                        return;
                }
                if (cache != null) {
                        cache.accept(playerId, messagePlayerUpdate.getItemData());
                }
                server.broadcast(connection -> connection.getId() != playerId, messagePlayerUpdate);
        }
}
