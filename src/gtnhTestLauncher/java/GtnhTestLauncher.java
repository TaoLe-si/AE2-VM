import java.io.File;
import java.net.URLClassLoader;
import java.util.Collections;
import java.util.Properties;
import net.minecraft.launchwrapper.LaunchClassLoader;

/** Give the vanilla block/item registries their expected Forge class loader.
 * Runs only JUnit. No game, server, world or client is created. */
public final class GtnhTestLauncher {
    public static void main(String[] args) throws Exception {
        URLClassLoader app = (URLClassLoader) GtnhTestLauncher.class.getClassLoader();
        LaunchClassLoader tests = new LaunchClassLoader(app.getURLs());
        Thread.currentThread().setContextClassLoader(tests);
        Class<?> fml = Class.forName("cpw.mods.fml.common.Loader", true, tests);
        Properties version = new Properties();
        try (java.io.InputStream in = tests.getResourceAsStream("fmlversion.properties")) {
            version.load(in);
        }
        Object[] data = {version.getProperty("fmlbuild.major.number"), version.getProperty("fmlbuild.minor.number"),
                version.getProperty("fmlbuild.revision.number"), version.getProperty("fmlbuild.build.number"),
                version.getProperty("fmlbuild.mcversion"), version.getProperty("fmlbuild.mcpversion"),
                new File("."), Collections.emptyList()};
        fml.getMethod("injectData", Object[].class).invoke(null, (Object) data);
        Class<?> logger = Class.forName("cpw.mods.fml.relauncher.FMLRelaunchLog", true, tests);
        java.lang.reflect.Field side = logger.getDeclaredField("side");
        side.setAccessible(true);
        side.set(null, side.getType().getField("SERVER").get(null));
        Class<?> junit = Class.forName("org.junit.platform.console.ConsoleLauncher", true, tests);
        junit.getMethod("main", String[].class).invoke(null, (Object) args);
    }
}
