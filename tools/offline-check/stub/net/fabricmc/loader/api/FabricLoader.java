package net.fabricmc.loader.api;
import java.nio.file.*;
public final class FabricLoader {
    private static final FabricLoader INSTANCE = new FabricLoader();
    public static FabricLoader getInstance(){return INSTANCE;}
    public Path getConfigDir(){return Paths.get(System.getProperty("guildmarket.testConfigDir","/tmp/gm-config"));}
}
