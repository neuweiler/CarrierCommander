package net.carriercommander.network;

import com.jme3.network.serializing.Serializer;
import net.carriercommander.network.messages.MessageGameStart;
import net.carriercommander.network.messages.MessageInitPlayer;
import net.carriercommander.network.messages.MessagePlayerAdded;
import net.carriercommander.network.messages.MessagePlayerReady;
import net.carriercommander.network.messages.MessagePlayerRemoved;
import net.carriercommander.network.messages.MessagePlayerUpdate;
import net.carriercommander.network.model.config.Island;
import net.carriercommander.network.model.player.GameItemData;

public class Utils {

	public static void initSerializers() {
		Serializer.registerClasses(
				MessagePlayerAdded.class,
				MessagePlayerRemoved.class,
				MessagePlayerUpdate.class,
				MessageInitPlayer.class,
				MessageGameStart.class,
				MessagePlayerReady.class,
				GameItemData.class,
				Island.class
		);
	}
}
