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

import com.jme3.network.Client;
import com.jme3.network.ClientStateListener;
import com.jme3.network.ClientStateListener.DisconnectInfo;
import com.jme3.network.Message;
import com.jme3.network.MessageListener;
import net.carriercommander.network.messages.MessageGameStart;
import net.carriercommander.network.messages.MessageInitPlayer;
import net.carriercommander.network.messages.MessagePlayerAdded;
import net.carriercommander.network.messages.MessagePlayerReady;
import net.carriercommander.network.messages.MessagePlayerRemoved;
import net.carriercommander.network.messages.MessagePlayerState;
import net.carriercommander.network.messages.MessagePlayerUpdate;
import net.carriercommander.network.model.player.PlayerData;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Handles all messages from the host on the network thread.
 *
 * <p>Handshake: on connect the host sends {@link MessagePlayerAdded} (our id)
 * and {@link MessageInitPlayer} (start position, islands, connections). The
 * client acknowledges init with {@code MessagePlayerReady}; once enough
 * players are ready the host broadcasts {@link MessageGameStart}.</p>
 *
 * <p>State transitions that touch the scene graph ({@code MessageGameStart})
 * are enqueued onto the update thread; item updates are applied by the
 * {@link SceneManager} which enqueues internally.</p>
 */
public class ClientListener implements MessageListener<Client>, ClientStateListener {

        private static final Logger logger = LoggerFactory.getLogger(ClientListener.class);

        private final SceneManager sceneManager;
        private final PlayerData playerData;
        private final SessionListener sessionListener;

        /**
         * Callbacks into {@link StateNetworkClient} for session-level events
         * that must run on the update thread.
         */
        public interface SessionListener {
                void onGameStart();

                void onDisconnect();
        }

        public ClientListener(SceneManager sceneManager, PlayerData playerData, SessionListener sessionListener) {
                this.sceneManager = sceneManager;
                this.playerData = playerData;
                this.sessionListener = sessionListener;
        }

        @Override
        public void messageReceived(Client source, Message message) {
                if (message instanceof MessagePlayerUpdate messagePlayerUpdate) {
                        sceneManager.updatePlayer(messagePlayerUpdate.getPlayerId(), messagePlayerUpdate.getItemData());
                        return;
                }
                if (message instanceof MessagePlayerAdded messagePlayerAdded) {
                        playerData.setId(messagePlayerAdded.getId());
                        sceneManager.setMyPlayerId(messagePlayerAdded.getId());
                        logger.info("assigned player id {}", messagePlayerAdded.getId());
                        // send our current items so the new player sees us immediately
                        source.send(new MessagePlayerUpdate(playerData.getId(), playerData.getAllItems()));
                        return;
                }
                if (message instanceof MessagePlayerRemoved messagePlayerRemoved) {
                        sceneManager.removePlayer(messagePlayerRemoved.getId());
                        return;
                }
                if (message instanceof MessagePlayerState messagePlayerState) {
                        // full world snapshot for a client which joined a running game (NET-8)
                        logger.info("world snapshot received: {} remote player states", messagePlayerState.getPlayerStates().size());
                        sceneManager.applyPlayerStates(messagePlayerState.getPlayerStates());
                        return;
                }
                if (message instanceof MessageInitPlayer messageInitPlayer) {
                        logger.info("init data received: start {}, {} islands, slot {}",
                                        messageInitPlayer.getStartPosition(), messageInitPlayer.getIslands().size(),
                                        messageInitPlayer.getPlayerSlot());
                        sceneManager.init(messageInitPlayer.getStartPosition(), messageInitPlayer.getIslands(),
                                        messageInitPlayer.getConnections());
                        // the scene is attached when the game starts (all players
                        // ready); confirm here that init has been processed
                        source.send(new MessagePlayerReady(playerData.getId()));
                        return;
                }
                if (message instanceof MessageGameStart) {
                        logger.info("game start received");
                        sceneManager.gameStarted();
                        sessionListener.onGameStart();
                }
        }

        @Override
        public void clientConnected(Client source) {
                // connection id is assigned here; the state listener in
                // StateNetworkClient sets up the player id and update message
        }

        @Override
        public void clientDisconnected(Client source, DisconnectInfo info) {
                logger.warn("disconnected from host: {}", info != null ? info.reason : "unknown");
                sessionListener.onDisconnect();
        }
}
