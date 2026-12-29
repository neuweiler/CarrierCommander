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

import com.jme3.app.Application;
import com.jme3.app.SimpleApplication;
import com.jme3.network.Client;
import com.jme3.network.ClientStateListener.DisconnectInfo;
import com.jme3.network.Network;
import com.simsilica.lemur.CallMethodAction;
import com.simsilica.lemur.OptionPanelState;
import net.carriercommander.Constants;
import net.carriercommander.Player;
import net.carriercommander.StatePlayer;
import net.carriercommander.network.NetworkConstants;
import net.carriercommander.network.SessionState;
import net.carriercommander.network.messages.MessagePlayerUpdate;
import net.carriercommander.network.model.player.GameItemData;
import net.carriercommander.network.model.player.PlayerData;
import net.carriercommander.ui.AbstractState;
import net.carriercommander.ui.menu.StateNetworkMenu;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.util.List;

/**
 * State to establish a connection to the host, replicate the local player's
 * items at a fixed rate and apply incoming remote updates.
 *
 * <p>Lifecycle: {@code CONNECTED} on transport up, {@code INIT} when init
 * data arrives (scene load starts), {@code READY} once the scene exists,
 * {@code IN_GAME} on the host's game-start broadcast. Sending starts with
 * {@code IN_GAME}; sampling and sending happen on the update thread at
 * {@link NetworkConstants#UPDATE_RATE} Hz.</p>
 */
public class StateNetworkClient extends AbstractState implements ClientListener.SessionListener {

        private static final Logger logger = LoggerFactory.getLogger(StateNetworkClient.class);

        private final PlayerData playerData = new PlayerData();
        private MessagePlayerUpdate messagePlayerUpdate;
        private Client networkClient;
        private SceneManager sceneManager;

        private volatile SessionState sessionState = SessionState.CONNECTED;
        private float updateTimer = 0;

        private final String host;
        private final int port;

        public StateNetworkClient(String host, int port) {
                this.host = host;
                this.port = port;
        }

        @Override
        protected void initialize(Application app) {
                sceneManager = new SceneManager((SimpleApplication) getApplication());
        }

        @Override
        protected void cleanup(Application app) {
                closeClient();
        }

        @Override
        protected void onEnable() {
                getApplication().setPauseOnLostFocus(false);
                connect();
        }

        private void connect() {
                try {
                        logger.info("connecting to {}, port {}", host, port);
                        networkClient = Network.connectToServer(Constants.GAME_NAME, Constants.GAME_VERSION, host, port, port);
                        networkClient.addMessageListener(new ClientListener(sceneManager, playerData, this));
                        networkClient.addClientStateListener(new ClientStateListenerImpl());
                        networkClient.start();
                        logger.info("connected !");
                } catch (IOException e) {
                        logger.error("unable to connect to {}:{}", host, port);
                        OptionPanelState optionPanel = getState(OptionPanelState.class);
                        if (optionPanel != null) {
                                optionPanel.show("Connection Error", "Unable to connect to " + host + ":" + port +
                                                "\nReason: " + e.getMessage(),
                                                new CallMethodAction("Ok", this, "reopenNetworkMenu"));
                        } else {
                                reopenNetworkMenu();
                        }
                }
        }

        @Override
        protected void onDisable() {
                closeClient();
        }

        private void closeClient() {
                if (networkClient != null) {
                        networkClient.close();
                        networkClient = null;
                }
        }

        @Override
        public void update(float tpf) {
                sceneManager.update(tpf);

                if (sessionState != SessionState.IN_GAME) {
                        return;
                }
                StatePlayer statePlayer = getState(StatePlayer.class);
                if (statePlayer == null) {
                        return;
                }

                updateTimer += tpf;
                if (updateTimer < NetworkConstants.UPDATE_INTERVAL) {
                        return;
                }
                updateTimer = 0;

                Player player = statePlayer.getPlayer();
                if (player.getItemRemovedListener() == null) {
                        // hook destruction so the next tick ships the destroy flag
                        player.setItemRemovedListener(playerData::remove);
                }
                player.getItems().forEach(playerData::update);

                if (networkClient != null && networkClient.isConnected()) {
                        List<GameItemData> updatedItems = playerData.collectUpdates();
                        if (!updatedItems.isEmpty()) {
                                messagePlayerUpdate.setItemData(updatedItems);
                                networkClient.send(messagePlayerUpdate);
                        }
                }
        }

        @Override
        public void onGameStart() {
                sessionState = SessionState.IN_GAME;
                if (messagePlayerUpdate == null) {
                        messagePlayerUpdate = new MessagePlayerUpdate(playerData.getId());
                }
                logger.info("in game - {} items replicated at {} Hz", playerData.getAllItems().size(), NetworkConstants.UPDATE_RATE);
        }

        @Override
        public void onDisconnect() {
                sessionState = SessionState.CONNECTED;
                messagePlayerUpdate = null;
                // the disconnect callback may run on the network thread
                getApplication().enqueue(() -> {
                        reopenNetworkMenu();
                        return null;
                });
        }

        private void reopenNetworkMenu() {
                StateNetworkMenu menu = getStateManager().getState(StateNetworkMenu.class);
                if (menu != null) {
                        menu.setEnabled(true);
                }
        }

        public SessionState getSessionState() {
                return sessionState;
        }

        /**
         * Client transport callbacks. Kept separate from {@link ClientListener}
         * so connection events and message handling stay readable.
         */
        private class ClientStateListenerImpl implements com.jme3.network.ClientStateListener {

                @Override
                public void clientConnected(Client c) {
                        logger.info("transport connected, connection id {}", c.getId());
                        sessionState = SessionState.CONNECTED;
                        sceneManager.setMyPlayerId(c.getId());
                        playerData.setId(c.getId());
                        messagePlayerUpdate = new MessagePlayerUpdate(c.getId());
                }

                @Override
                public void clientDisconnected(Client c, DisconnectInfo info) {
                        logger.warn("client disconnected: {}", info != null ? info.reason : "unknown");
                        onDisconnect();
                }
        }
}