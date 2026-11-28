package client.sin30.render.sin30;

import static org.lwjgl.opengl.GL33.*;

/** Explicit position4/color4/uv2/normal3/lightUV2 layout for future model/ESP rendering. */
public final class Sin30Mesh implements AutoCloseable {
    public static final int FLOATS_PER_VERTEX = 15;
    private final int vao = glGenVertexArrays(), buffer = glGenBuffers();

    public Sin30Mesh() {
        try (var state = new Sin30GlState()) {
            glBindVertexArray(vao);
            glBindBuffer(GL_ARRAY_BUFFER, buffer);
            int[] sizes = {4, 4, 2, 3, 2};
            int offset = 0;
            for (int i = 0; i < sizes.length; i++) {
                glEnableVertexAttribArray(i);
                glVertexAttribPointer(i, sizes[i], GL_FLOAT, false, FLOATS_PER_VERTEX * Float.BYTES, offset * Float.BYTES);
                offset += sizes[i];
            }
        }
    }

    public void draw(int primitive, float[] vertices) {
        if (vertices.length % FLOATS_PER_VERTEX != 0) throw new IllegalArgumentException("Incomplete vertex");
        glBindVertexArray(vao);
        glBindBuffer(GL_ARRAY_BUFFER, buffer);
        glBufferData(GL_ARRAY_BUFFER, vertices, GL_STREAM_DRAW);
        glDrawArrays(primitive, 0, vertices.length / FLOATS_PER_VERTEX);
    }

    public void draw(int primitive, java.nio.FloatBuffer vertices) {
        if (vertices.remaining() % FLOATS_PER_VERTEX != 0) throw new IllegalArgumentException("Incomplete vertex");
        glBindVertexArray(vao);
        glBindBuffer(GL_ARRAY_BUFFER, buffer);
        glBufferData(GL_ARRAY_BUFFER, vertices, GL_STREAM_DRAW);
        glDrawArrays(primitive, 0, vertices.remaining() / FLOATS_PER_VERTEX);
    }

    void quad(float left, float bottom, float right, float top) {
        float[] data = new float[6 * FLOATS_PER_VERTEX];
        float[][] corners = {{left,bottom,0,0},{right,bottom,1,0},{right,top,1,1},
                {left,bottom,0,0},{right,top,1,1},{left,top,0,1}};
        int i = 0;
        for (float[] p : corners) {
            float[] vertex = {p[0],p[1],0,1, 1,1,1,1, p[2],p[3], 0,0,1, 0,0};
            System.arraycopy(vertex, 0, data, i, FLOATS_PER_VERTEX);
            i += FLOATS_PER_VERTEX;
        }
        draw(GL_TRIANGLES, data);
    }

    void panel(float x, float y, float width, float height, int tint, float opacity) {
        float[] data = new float[6 * FLOATS_PER_VERTEX];
        float[][] corners = {{0,0},{1,0},{1,1},{0,0},{1,1},{0,1}};
        int i = 0;
        for (float[] p : corners) {
            float[] vertex = {x + p[0] * width, y + p[1] * height, 0, 1,
                    ((tint >> 16) & 255) / 255.0f, ((tint >> 8) & 255) / 255.0f,
                    (tint & 255) / 255.0f, opacity,
                    (p[0] - .5f) * width, (p[1] - .5f) * height, 0, 0, 1, 0, 0};
            System.arraycopy(vertex, 0, data, i, FLOATS_PER_VERTEX);
            i += FLOATS_PER_VERTEX;
        }
        draw(GL_TRIANGLES, data);
    }

    @Override public void close() { glDeleteBuffers(buffer); glDeleteVertexArrays(vao); }
}
