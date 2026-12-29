package net.carriercommander.network.model.player;

import com.jme3.network.serializing.Serializable;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import net.carriercommander.objects.resources.ResourceItem;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Wire representation of one {@link net.carriercommander.objects.resources.ResourceContainer}
 * entry. The resource is identified by its simple class name so the receiving
 * side can re-instantiate it; the weight limit travels along so a client with
 * a different stock of resource definitions still gets a sane limit.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Serializable
public class ResourceContainerData {

	private static final Logger logger = LoggerFactory.getLogger(ResourceContainerData.class);

	private String itemClass;
	private int amount;
	private int weightLimit;

	public ResourceContainerData(ResourceItem item, int amount, int weightLimit) {
		this(item.getClass().getSimpleName(), amount, weightLimit);
	}

	/**
	 * Re-instantiate the resource referenced by this data.
	 *
	 * @return null when the class is unknown on this side
	 */
	public ResourceItem instantiate() {
		try {
			Class<?> clazz = Class.forName("net.carriercommander.objects.resources." + itemClass);
			return (ResourceItem) clazz.getDeclaredConstructor().newInstance();
		} catch (Exception e) {
			logger.warn("unable to instantiate resource '{}'", itemClass);
			return null;
		}
	}
}
