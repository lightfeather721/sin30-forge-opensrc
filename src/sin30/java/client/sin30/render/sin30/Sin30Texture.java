package client.sin30.render.sin30;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;
import org.lwjgl.BufferUtils;
import static org.lwjgl.opengl.GL33.*;

final class Sin30Texture implements AutoCloseable {
    final int id, width, height;

    Sin30Texture(String path, boolean bilinear) {
        try {
            var input = new MemoryCacheImageInputStream(new ByteArrayInputStream(Sin30Resources.bytes(path)));
            var image = ImageIO.read(input); // Closes input when a reader accepts the image.
            if (image == null) {
                input.close();
                throw new IOException("Invalid image: " + path);
            }
            width = image.getWidth(); height = image.getHeight();
            var data = BufferUtils.createByteBuffer(width * height * 4);
            for (int y = 0; y < height; y++) for (int x = 0; x < width; x++) {
                int pixel = image.getRGB(x, y);
                data.put((byte) (pixel >> 16)).put((byte) (pixel >> 8)).put((byte) pixel).put((byte) (pixel >> 24));
            }
            data.flip();
            try (var state = new Sin30GlState()) {
                Sin30GlState.prepareUpload();
                id = glGenTextures();
                Sin30GlState.texture(0, id);
                glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, width, height, 0, GL_RGBA, GL_UNSIGNED_BYTE, data);
                glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, bilinear ? GL_LINEAR : GL_NEAREST);
                glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, bilinear ? GL_LINEAR : GL_NEAREST);
                glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
                glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
            }
        } catch (IOException e) { throw new IllegalStateException(path, e); }
    }

    @Override public void close() { glDeleteTextures(id); }
}
