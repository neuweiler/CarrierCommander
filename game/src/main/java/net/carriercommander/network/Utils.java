package net.carriercommander.network;

import com.jme3.network.serializing.Serializer;
import com.jme3.network.serializing.serializers.CollectionSerializer;
import net.carriercommander.network.messages.MessageGameStart;
import net.carriercommander.network.messages.MessageInitPlayer;
import net.carriercommander.network.messages.MessagePlayerAdded;
import net.carriercommander.network.messages.MessagePlayerReady;
import net.carriercommander.network.messages.MessagePlayerRemoved;
import net.carriercommander.network.messages.MessagePlayerState;
import net.carriercommander.network.messages.MessagePlayerUpdate;
import net.carriercommander.network.model.config.Island;
import net.carriercommander.network.model.player.GameItemData;
import net.carriercommander.network.model.player.PlayerState;
import net.carriercommander.network.model.player.ResourceContainerData;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;

public class Utils {

	private static final Logger logger = LoggerFactory.getLogger(Utils.class);

	public static void initSerializers() {
		Serializer.registerClasses(
				MessagePlayerAdded.class,
				MessagePlayerRemoved.class,
				MessagePlayerUpdate.class,
				MessagePlayerState.class,
				MessageInitPlayer.class,
				MessageGameStart.class,
				MessagePlayerReady.class,
				GameItemData.class,
				PlayerState.class,
				ResourceContainerData.class,
				Island.class
		);
	}

	/**
	 * Every list that may cross the wire has to be an exact {@link ArrayList}
	 * on the sending side: jme3's {@code CollectionSerializer} writes the
	 * concrete class of the collection and the receiver must have it
	 * registered. JDK 9+ factories like {@code List.copyOf(...)} or
	 * {@code stream().toList()} produce {@code ImmutableCollections$ListN},
	 * which is unregistered - serialization then throws and jme3 tears the
	 * whole connection down as "unhandled error". These helpers normalize any
	 * list at the message boundaries.
	 */
	public static <T> List<T> serializable(List<T> source) {
		return source == null ? new ArrayList<>() : new ArrayList<>(source);
	}

	/** {@link #serializable(List)} for the nested connection lists of a GameConfig. */
	public static List<List<String>> serializableConnections(List<List<String>> source) {
		if (source == null) {
			return new ArrayList<>();
		}
		List<List<String>> result = new ArrayList<>(source.size());
		for (List<String> entry : source) {
			result.add(serializable(entry));
		}
		return result;
	}

	/** Normalizes both list fields of a {@link PlayerState} to plain {@link ArrayList}s. */
	public static PlayerState serializableState(PlayerState state) {
		PlayerState copy = new PlayerState();
		copy.setPlayerId(state.getPlayerId());
		copy.setItems(serializable(state.getItems()));
		copy.setResources(serializable(state.getResources()));
		return copy;
	}

	/** {@link #serializableState(PlayerState)} applied to every entry. */
	public static List<PlayerState> serializableStates(List<PlayerState> states) {
		List<PlayerState> result = new ArrayList<>(states.size());
		for (PlayerState state : states) {
			result.add(serializableState(state));
		}
		return result;
	}

	/**
	 * Registers every collection class that may occur in a message with the
	 * jme3 {@code CollectionSerializer}.
	 *
	 * <p>jme3 registers only a handful of collection types out of the box
	 * ({@code ArrayList}, {@code HashSet}, ...) and {@code CollectionSerializer}
	 * writes the <em>concrete</em> class of every collection it sees. A list
	 * created by {@code List.copyOf(...)}, {@code List.of(...)} or
	 * {@code stream().toList()} is an internal {@code ImmutableCollections$ListN},
	 * which is not registered: {@code Serializer.writeClassAndObject} then
	 * resolves it to the generic {@code AbstractCollection} registration,
	 * fails its exact-type check and throws. Because the exception escapes
	 * {@code Connection.send}, jme3 treats it as an unhandled protocol error
	 * and tears the <em>whole connection</em> down - one bad list kills every
	 * player. Normalizing at the message boundaries (see
	 * {@link #serializable(List)}) prevents it; registering the JDK immutable
	 * collections as well is the safety net for the paths we did not convert.
	 */
	public static void registerCollectionClasses() {
		CollectionSerializer serializer = new CollectionSerializer();
		// java.util.ImmutableCollections is package private; the list classes
		// behind List.of/List.copyOf/stream().toList() have to be looked up by
		// name. A missing class is not an error - it only means this JDK
		// version does not produce that shape.
		registerByName("java.util.ImmutableCollections$List0", serializer);
		registerByName("java.util.ImmutableCollections$List1", serializer);
		registerByName("java.util.ImmutableCollections$List2", serializer);
		registerByName("java.util.ImmutableCollections$ListN", serializer);
		registerByName("java.util.ImmutableCollections$List12", serializer);
		registerByName("java.util.ImmutableCollections$SubList", serializer);
		registerByName("java.util.Collections$UnmodifiableRandomAccessList", serializer);
		registerByName("java.util.Collections$UnmodifiableList", serializer);
		registerByName("java.util.Collections$EmptyList", serializer);
	}

	private static void registerByName(String className, Serializer serializer) {
		try {
			Serializer.registerClass(Class.forName(className), serializer);
		} catch (ClassNotFoundException e) {
			logger.debug("collection class not available: {}", className);
		}
	}
}
