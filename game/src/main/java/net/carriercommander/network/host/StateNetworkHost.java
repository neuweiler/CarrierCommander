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

import com.jme3.app.Application;
import com.jme3.network.ConnectionListener;
import com.jme3.network.HostedConnection;
import com.jme3.network.Network;
import com.jme3.network.Server;
import com.simsilica.lemur.ActionButton;
import com.simsilica.lemur.CallMethodAction;
import com.simsilica.lemur.Label;
import com.simsilica.lemur.style.ElementId;
import net.carriercommander.Constants;
import net.carriercommander.network.client.StateNetworkClient;
import net.carriercommander.network.model.config.GameConfig;
import net.carriercommander.network.model.config.GameType;
import net.carriercommander.ui.WindowState;
import net.carriercommander.ui.controls.widgets.Window;
import net.carriercommander.ui.menu.StateNetworkMenu;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;

/**
 * Owns the game server: accepts connections, delegates session bookkeeping to
 * the {@link SessionManager} (which assigns start positions and starts the
 * game once enough players are ready) and relays item updates via the
 * {@link PlayerManager}.
 */
public class StateNetworkHost extends WindowState implements ConnectionListener {

        private static final Logger logger = LoggerFactory.getLogger(StateNetworkHost.class);

        private Server server;
        private SessionManager sessionManager;
        private PlayerManager playerManager;
        private PlayerMessageListener messageListener;

        private final int port;
        private final GameConfig gameConfig;
        private final GameType gameType;
        private final int minimumPlayers;

        public StateNetworkHost(GameConfig gameConfig, GameType gameType, int port, int minimumPlayers) {
                this.port = port;
                this.gameConfig = gameConfig;
                this.gameType = gameType;
                this.minimumPlayers = minimumPlayers;
        }

        @Override
        protected void initialize(Application app) {
                try {
                        server = Network.createServer(Constants.GAME_NAME, Constants.GAME_VERSION, port, port);
                        server.addConnectionListener(this);

                        sessionManager = new SessionManager(server, gameConfig, gameType, minimumPlayers);
                        playerManager = new PlayerManager(server);
                        // keep the session cache fresh so late joiners get full snapshots
                        playerManager.setUpdateCacheListener(sessionManager::playerUpdate);
                        messageListener = new PlayerMessageListener(playerManager, sessionManager);
                        server.addMessageListener(messageListener);
                        server.start();

                        logger.info("Server started on port {}...", port);

                        window = new Window();

                        window.addChild(new Label("Hosting Control", new ElementId("title")));
                        window.addChild(new Label("Server running on port " + port));
                        window.addChild(new ActionButton(new CallMethodAction("Join Game", this, "joinGame")));
                        window.addChild(new ActionButton(new CallMethodAction("Stop Hosting", this, "stopHosting")));

                        scaleAndPosition(app.getCamera(), 1, 0);
                } catch (IOException e) {
                        logger.error("failed to start the server", e);
                }
        }

        @Override
        protected void cleanup(Application app) {
                if (server != null) {
                        server.removeConnectionListener(this);
                        if (messageListener != null) {
                                server.removeMessageListener(messageListener);
                        }
                        server.close();
                        server = null;
                }
                logger.info("Server stopped...");
        }

        @Override
        public void connectionAdded(Server server, HostedConnection connection) {
                logger.info("client {} connected to host", connection.getId());
                playerManager.addPlayer(connection.getId());
                // playerConnected also hands a running game's world snapshot to the newcomer
                sessionManager.playerConnected(connection);
        }

        @Override
        public void connectionRemoved(Server server, HostedConnection connection) {
                logger.info("client {} disconnected from host", connection.getId());
                sessionManager.playerDisconnected(connection.getId());
                playerManager.removePlayer(connection.getId());
        }

        /**
         * The host joins as a regular client so it replicates its items like
         * everybody else. It is attached on top of this state (the server keeps
         * running underneath) and returns here on disconnect or stop.
         */
        private void joinGame() {
                getStateManager().attach(new StateNetworkClient("localhost", port));
                setEnabled(false);
        }

        private void stopHosting() {
                StateNetworkMenu menu = getStateManager().getState(StateNetworkMenu.class);
                if (menu != null) {
                        menu.setEnabled(true);
                }
                getStateManager().detach(this);
        }
}
