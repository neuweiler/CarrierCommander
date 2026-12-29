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

import com.jme3.network.HostedConnection;
import com.jme3.network.Message;
import com.jme3.network.MessageListener;
import net.carriercommander.network.messages.MessagePlayerReady;
import net.carriercommander.network.messages.MessagePlayerState;
import net.carriercommander.network.messages.MessagePlayerUpdate;
import net.carriercommander.network.model.player.PlayerState;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Handles client messages on the server: item updates (relayed via
 * {@link PlayerManager}) and ready signals (forwarded to the
 * {@link SessionManager}).
 */
public class PlayerMessageListener implements MessageListener<HostedConnection> {

        private static final Logger logger = LoggerFactory.getLogger(PlayerMessageListener.class);

        private final PlayerManager playerManager;
        private final SessionManager sessionManager;

        public PlayerMessageListener(PlayerManager playerManager, SessionManager sessionManager) {
                this.playerManager = playerManager;
                this.sessionManager = sessionManager;
        }

        @Override
        public void messageReceived(HostedConnection hostedConnection, Message message) {
                int connectionId = hostedConnection.getId();
                if (message instanceof MessagePlayerUpdate messagePlayerUpdate) {
                        playerManager.updatePlayer(connectionId, messagePlayerUpdate);
                        if (logger.isTraceEnabled()) {
                                logger.trace("playerData received from {}: {}", messagePlayerUpdate.getPlayerId(), messagePlayerUpdate.getItemData());
                        }
                        return;
                }
                if (message instanceof MessagePlayerState messagePlayerState) {
                        // a client reports its own full state (join/reconnect);
                        // trust the connection id, not the payload: a client must
                        // never be able to write the state of somebody else
                        for (PlayerState playerState : messagePlayerState.getPlayerStates()) {
                                if (playerState.getPlayerId() != connectionId) {
                                        logger.error("player {} reported the state of player {} - using the connection id",
                                                connectionId, playerState.getPlayerId());
                                }
                                sessionManager.playerUpdate(connectionId, playerState);
                        }
                        return;
                }
                if (message instanceof MessagePlayerReady messagePlayerReady) {
                        if (messagePlayerReady.getPlayerId() != connectionId) {
                                logger.error("player {} sent ready for player {}", connectionId, messagePlayerReady.getPlayerId());
                                return;
                        }
                        sessionManager.playerReady(connectionId);
                }
        }
}
