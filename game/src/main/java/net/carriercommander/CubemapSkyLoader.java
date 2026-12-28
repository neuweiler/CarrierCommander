package net.carriercommander;

import com.jme3.asset.AssetManager;
import com.jme3.scene.Spatial;
import com.jme3.texture.Image;
import com.jme3.texture.Texture;
import com.jme3.texture.Texture2D;
import com.jme3.texture.image.ColorSpace;
import com.jme3.util.BufferUtils;
import com.jme3.util.SkyFactory;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;

public final class CubemapSkyLoader {

	private CubemapSkyLoader() {
	}

	/**
	 * Loads a horizontal-cross cubemap PNG and creates a jME sky.
	 * <p>
	 * Expected layout (4x3):
	 * <p>
	 * [ ][UP][ ][ ]
	 * [L][F ][R][B]
	 * [ ][DN][ ][ ]
	 * <p>
	 * L = Left, F = Front, R = Right, B = Back
	 */
	public static Spatial load(
			AssetManager assetManager,
			String assetPath) throws IOException {

		BufferedImage cross;

		try (InputStream in = assetManager
				.locateAsset(new com.jme3.asset.AssetKey<>(assetPath))
				.openStream()) {

			cross = ImageIO.read(in);
		}

		if (cross == null) {
			throw new IOException(
					"Cannot decode cubemap: " + assetPath);
		}

		int width = cross.getWidth();
		int height = cross.getHeight();

		if (width % 4 != 0 || height % 3 != 0
				|| width / 4 != height / 3) {
			throw new IOException("Invalid horizontal-cross dimensions: " + width + "x" + height);
		}

		int size = width / 4;

		// Extract the six faces using the horizontal-cross layout.
		Texture left = extract(cross, 0, 1, size, 0, true);
		Texture front = extract(cross, 1, 1, size, 0, true);
		Texture right = extract(cross, 2, 1, size, 0, true);
		Texture back = extract(cross, 3, 1, size, 0, true);
		Texture top = extract(cross, 1, 0, size, 180, false);
		Texture bottom = extract(cross, 1, 2, size, 180, false);

		return SkyFactory.createSky(
				assetManager,
				left,
				right,
				back,
				front,
				top,
				bottom
		);
	}

	private static Texture extract(
			BufferedImage source,
			int column,
			int row,
			int size,
			int rotation,
			boolean flipX) {

		ByteBuffer data = BufferUtils.createByteBuffer(
				size * size * 4
		);

		for (int y = 0; y < size; y++) {
			for (int x = 0; x < size; x++) {

				int sx = x;
				int sy = y;

				if (flipX) {
					sx = size - 1 - sx;
				}

				int tx, ty;

				switch (rotation) {
					case 90:
						tx = sy;
						ty = size - 1 - sx;
						break;
					case 180:
						tx = size - 1 - sx;
						ty = size - 1 - sy;
						break;
					case 270:
						tx = size - 1 - sy;
						ty = sx;
						break;
					default:
						tx = sx;
						ty = sy;
				}

				int argb = source.getRGB(
						column * size + tx,
						row * size + ty
				);

				data.put((byte) ((argb >> 16) & 0xFF));
				data.put((byte) ((argb >> 8) & 0xFF));
				data.put((byte) (argb & 0xFF));
				data.put((byte) ((argb >> 24) & 0xFF));
			}
		}

		data.flip();

		Image image = new Image(
				Image.Format.RGBA8,
				size,
				size,
				data,
				ColorSpace.sRGB
		);

		return new Texture2D(image);
	}
}