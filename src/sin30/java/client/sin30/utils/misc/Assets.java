package client.sin30.utils.misc;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;


















public final class Assets {
    private Assets() {
    }

    public static InputStream open(String classpath) {
        InputStream cp = Assets.class.getResourceAsStream(classpath);
        if (cp != null) return cp;
        String dir = System.getProperty("svc.resources");
        if (dir != null) {
            String relative = classpath.startsWith("/") ? classpath.substring(1) : classpath;
            File f = new File(dir, relative);
            if (f.isFile()) {
                try {
                    return new FileInputStream(f);
                } catch (IOException ignored) {
                }
            }
        }
        return null;
    }
}
