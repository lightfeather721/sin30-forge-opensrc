package client.sin30.render;

import client.sin30.render.FontRenderer;
import client.sin30.render.Fonts;

public final class FontPresets {
    public static FontRenderer googleSans(float size) {
        return Fonts.getRenderer("GoogleSans.ttf", size);
    }

    public static FontRenderer lucide(float size) {
        return Fonts.getRenderer("Lucide.ttf", size);
    }

    public static FontRenderer pingfang(float size) {
        return googleSans(size);
    }

    public static FontRenderer productSans(float size) {
        return googleSans(size);
    }

    public static FontRenderer astaSans(float size) {
        return googleSans(size);
    }

    public static FontRenderer poppinsRegular(float size) {
        return googleSans(size);
    }

    public static FontRenderer poppinsMedium(float size) {
        return googleSans(size);
    }

    public static FontRenderer poppinsBold(float size) {
        return googleSans(size);
    }

    public static FontRenderer sin30Icon(float size) {
        return Fonts.getRenderer("sin30icon-Regular.ttf", size);
    }

    public static FontRenderer museoSans(float size) {
        return googleSans(size);
    }

    public static FontRenderer materialIcons(float size) {
        return Fonts.getRenderer("MaterialIcons-Regular.ttf", size);
    }

    public static FontRenderer axiformaBold(float size) {
        return googleSans(size);
    }

    public static FontRenderer axiformaRegular(float size) {
        return googleSans(size);
    }

    public static FontRenderer axiformaExtraBold(float size) {
        return googleSans(size);
    }
}
