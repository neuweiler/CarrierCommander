package net.carriercommander.network.model.player;

import com.jme3.network.serializing.Serializable;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

/**
 * Complete state of one player: identity, stockpile and all replicated items.
 * Used for the full-state snapshots the host keeps per player and hands to
 * late joiners and reconnecting clients (NET-8).
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Serializable
public class PlayerState {

	/** id of the owning player/connection */
	private int playerId;
	/** stockpile of the owning player's carrier */
	private List<ResourceContainerData> resources = new ArrayList<>();
	/** all replicated items of the owning player */
	private List<GameItemData> items = new ArrayList<>();
}
