package client.sin30.render;

import client.sin30.render.GlyphPage;

record Glyph(int u, int v, int width, int height, int baselineOffset, char value, GlyphPage owner) {
}
