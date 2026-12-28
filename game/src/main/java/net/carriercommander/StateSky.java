package net.carriercommander;

import com.jme3.app.Application;
import com.jme3.scene.Spatial;
import com.jme3.util.SkyFactory;
import net.carriercommander.ui.AbstractState;

import java.util.Random;

public class StateSky extends AbstractState {

	private Spatial sky;

	private final String imagePrefix = "Scenes/Panorama_Sky_";
	private final String imageSuffix = ".png";

	private final Random random = new Random();

	@Override
	protected void initialize(Application app) {
		sky = SkyFactory.createSky(
				app.getAssetManager(),
				String.format("%s%02d%s", imagePrefix , random.nextInt(25) + 1, imageSuffix),
				SkyFactory.EnvMapType.EquirectMap
		);
/*		try {
			sky = CubemapSkyLoader.load(
					app.getAssetManager(),
					"Scenes/Cubemap_Sky_22-512x512.png"
			);
		} catch (IOException e) {
			throw new RuntimeException(e);
		}*/
//		sky.setLocalScale(350);
	}

	@Override
	protected void cleanup(Application app) {
	}

	@Override
	protected void onEnable() {
		getRootNode().attachChild(sky);
	}

	@Override
	protected void onDisable() {
		sky.removeFromParent();
	}
}
