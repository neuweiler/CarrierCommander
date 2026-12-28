package net.carriercommander.network.host;

import com.jme3.network.Message;
import com.jme3.network.Server;
import net.carriercommander.network.model.config.GameConfig;
import net.carriercommander.network.model.config.GameType;
import net.carriercommander.network.model.config.Island;
import net.carriercommander.network.model.config.PlayerConfig;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Session/lobby logic without a live server: a dynamic proxy for
 * {@link HostedConnection} records what is sent to each client, and a proxy
 * {@link Server} records broadcasts. Guards the slot assignment, ready-gate
 * and start-broadcast behaviour built in NET-1/NET-2.
 */
class SessionManagerTest {

	private RecordingServer server;
	private GameConfig gameConfig;

	@BeforeEach
	void setUp() {
		server = new RecordingServer();
		gameConfig = new GameConfig();
		Island island = new Island();
		island.setName("Alpha");
		gameConfig.setIslands(List.of(island));
		gameConfig.setConnections(List.of(List.of("Alpha", "Bravo"), List.of("Bravo", "Charlie")));

		GameType gameType = new GameType();
		gameType.setName("skirmish");
		PlayerConfig p1 = new PlayerConfig();
		p1.setX(100);
		p1.setZ(200);
		PlayerConfig p2 = new PlayerConfig();
		p2.setX(300);
		p2.setZ(400);
		gameType.setPlayer(List.of(p1, p2));

		server.gameType = gameType;
	}

	@Test
	void slotsAssignedByConnectionOrderAndGameTypeStartUsed() {
		SessionManager sessionManager = new SessionManager(server.proxy(), gameConfig, server.gameType, 2);

		RecordingConnection first = server.connection(1);
		sessionManager.playerConnected(first.proxy());
		RecordingConnection second = server.connection(2);
		sessionManager.playerConnected(second.proxy());

		assertEquals(0, first.slot);
		assertEquals(1, second.slot);

		// first client got the game type's player[0] start position
		assertEquals(100f, first.startPosition().getX());
		assertEquals(200f, first.startPosition().getZ());
		// second client got player[1]
		assertEquals(300f, second.startPosition().getX());
		assertEquals(400f, second.startPosition().getZ());

		assertFalse(sessionManager.isStarted());
		assertEquals(2, sessionManager.getPlayers().size());
	}

	@Test
	void thirdPlayerFallsBackToLineFormation() {
		SessionManager sessionManager = new SessionManager(server.proxy(), gameConfig, server.gameType, 3);

		RecordingConnection a = server.connection(1);
		RecordingConnection b = server.connection(2);
		RecordingConnection c = server.connection(3);
		sessionManager.playerConnected(a.proxy());
		sessionManager.playerConnected(b.proxy());
		sessionManager.playerConnected(c.proxy());

		assertEquals(2, c.slot);
		// b uses game type player[1] (z=400); c is beyond the configs and falls
		// back to the line formation: FALLBACK_START.z - slot * spacing
		assertEquals(400f, b.startPosition().getZ());
		assertEquals(1700f - 2 * 300f, c.startPosition().getZ());
	}

	@Test
	void gameStartsOnlyWhenMinimumPlayersReady() {
		SessionManager sessionManager = new SessionManager(server.proxy(), gameConfig, server.gameType, 2);

		sessionManager.playerConnected(server.connection(1).proxy());
		sessionManager.playerConnected(server.connection(2).proxy());

		sessionManager.playerReady(1);
		assertFalse(sessionManager.isStarted());
		assertEquals(0, server.broadcasts.size());

		sessionManager.playerReady(2);
		assertTrue(sessionManager.isStarted());
		assertEquals(1, server.broadcasts.size());
		assertTrue(server.broadcasts.get(0) instanceof net.carriercommander.network.messages.MessageGameStart);

		// a third ready player after start must not re-broadcast
		sessionManager.playerConnected(server.connection(3).proxy());
		sessionManager.playerReady(3);
		assertEquals(1, server.broadcasts.size());
	}

	@Test
	void disconnectRemovesPlayer() {
		SessionManager sessionManager = new SessionManager(server.proxy(), gameConfig, server.gameType, 2);

		sessionManager.playerConnected(server.connection(1).proxy());
		sessionManager.playerConnected(server.connection(2).proxy());
		sessionManager.playerDisconnected(2);

		assertEquals(1, sessionManager.getPlayers().size());
		assertEquals(0, sessionManager.getPlayers().get(0).getSlot());
	}

	@Test
	void initMessageCarriesIslandsAndConnections() {
		SessionManager sessionManager = new SessionManager(server.proxy(), gameConfig, server.gameType, 1);

		RecordingConnection connection = server.connection(1);
		sessionManager.playerConnected(connection.proxy());
		net.carriercommander.network.messages.MessageInitPlayer init = connection.sentInit();

		assertEquals(1, init.getIslands().size());
		assertEquals("Alpha", init.getIslands().get(0).getName());
		assertEquals(2, init.getConnections().size());
		assertEquals(0, init.getPlayerSlot());
	}

	// --- test doubles -----------------------------------------------------

	/** Records broadcasts and hands out recording connections with fixed ids. */
	private static class RecordingServer {

		GameType gameType;
		final List<Message> broadcasts = new ArrayList<>();
		private Server proxy;

		Server proxy() {
			if (proxy == null) {
				proxy = (Server) java.lang.reflect.Proxy.newProxyInstance(
						getClass().getClassLoader(),
						new Class<?>[] { Server.class },
						(p, method, args) -> {
							if (method.getName().equals("broadcast")) {
								for (Object arg : args) {
									if (arg instanceof Message message) {
										broadcasts.add(message);
									}
								}
								return null;
							}
							if (method.getReturnType() == boolean.class) {
								return false;
							}
							return null;
						});
			}
			return proxy;
		}

		RecordingConnection connection(int id) {
			return new RecordingConnection(id, this);
		}
	}

	/**
	 * HostedConnection that records what the session sends to it. Implemented
	 * as a dynamic proxy because HostedConnection has many methods irrelevant
	 * to session bookkeeping.
	 */
	private static class RecordingConnection implements java.lang.reflect.InvocationHandler {

		private final int id;
		private final RecordingServer server;
		private final List<Message> sent = new ArrayList<>();
		private int slot;
		private com.jme3.math.Vector3f startPosition;

		RecordingConnection(int id, RecordingServer server) {
			this.id = id;
			this.server = server;
		}

		com.jme3.network.HostedConnection proxy() {
			return (com.jme3.network.HostedConnection) java.lang.reflect.Proxy.newProxyInstance(
					getClass().getClassLoader(),
					new Class<?>[] { com.jme3.network.HostedConnection.class },
					this);
		}

		@Override
		public Object invoke(Object proxy, java.lang.reflect.Method method, Object[] args) {
			switch (method.getName()) {
				case "getId":
					return id;
				case "send":
					if (args != null && args.length == 1 && args[0] instanceof Message message) {
						sent.add(message);
						if (message instanceof net.carriercommander.network.messages.MessageInitPlayer init) {
							startPosition = init.getStartPosition();
							slot = init.getPlayerSlot();
						}
					}
					return null;
				case "getServer":
					return server.proxy();
				case "toString":
					return "RecordingConnection[" + id + "]";
				case "hashCode":
					return id;
				case "equals":
					return proxy == args[0];
				default:
					if (method.getReturnType() == boolean.class) {
						return false;
					}
					return null;
			}
		}

		int slot() {
			return slot;
		}

		com.jme3.math.Vector3f startPosition() {
			return startPosition;
		}

		net.carriercommander.network.messages.MessageInitPlayer sentInit() {
			return sent.stream()
					.filter(m -> m instanceof net.carriercommander.network.messages.MessageInitPlayer)
					.map(m -> (net.carriercommander.network.messages.MessageInitPlayer) m)
					.findFirst()
					.orElseThrow();
		}
	}
}