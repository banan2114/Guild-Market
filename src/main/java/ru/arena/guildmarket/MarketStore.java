package ru.arena.guildmarket;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;
import ru.arena.guildmarket.economy.*;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.Arrays;
import static java.nio.file.StandardOpenOption.*;

/** Bounded strict reads and forced, atomic publication. No non-atomic overwrite fallback. */
public final class MarketStore {
    public static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    public enum Stage { WRITE_TEMP, BACKUP, PUBLISH }
    @FunctionalInterface public interface Checkpoint { void before(Stage stage) throws IOException; }
    private final Path path;
    private final Checkpoint checkpoint;
    private byte[] expectedDisk;
    public MarketStore(Path path) { this(path, stage -> {}); }
    /** Injection point for deterministic I/O failure tests. */
    public MarketStore(Path path, Checkpoint checkpoint) { this.path = path; this.checkpoint = checkpoint; }
    private Path sibling(String suffix) { return path.resolveSibling(path.getFileName() + suffix); }
    public static MarketConfig loadConfig() throws IOException {
        Path p = FabricLoader.getInstance().getConfigDir().resolve("guildmarket.json");
        MarketConfig c;
        if (Files.exists(p)) {
            if (Files.size(p) > 1_000_000) throw new IOException("Слишком большой конфиг");
            var original=StateJson.parse(Files.readString(p)).getAsJsonObject();
            c = GSON.fromJson(original, MarketConfig.class);
            if(c!=null && CatalogUpgrade.apply(c,original)) {
                c.validate();Path backup=p.resolveSibling("guildmarket.pre-0.2.json.bak");
                // Name kept from 0.2: the first (oldest) snapshot is never overwritten by later editions.
                if(!Files.exists(backup))Files.copy(p,backup);
                Path temp=p.resolveSibling("guildmarket.config-upgrade.tmp");
                writeForced(temp,GSON.toJson(c).getBytes(StandardCharsets.UTF_8));replace(temp,p);
            }
        } else { c = new MarketConfig(); Files.createDirectories(p.getParent()); Files.writeString(p, GSON.toJson(c), StandardCharsets.UTF_8); }
        if (c == null) throw new IOException("Пустой конфиг: " + p);
        c.validate(); return c;
    }
    public synchronized MarketState load() throws IOException {
        if (!Files.exists(path)) {
            if (Files.exists(sibling(".bak")) || Files.exists(sibling(".tmp")) || Files.exists(sibling(".bak.tmp")))
                throw new IOException("Основной файл отсутствует, найдены следы сохранения. Восстановите согласованную копию мира; автоматического сброса нет.");
            expectedDisk = null; return new MarketState();
        }
        if (Files.size(path) > 8_000_000) throw new IOException("Слишком большой файл экономики");
        byte[] bytes = Files.readAllBytes(path);
        MarketState state = StateJson.decode(decodeUtf8(bytes));
        expectedDisk = bytes; return state;
    }
    public synchronized void save(MarketState state) throws IOException {
        String json = GSON.toJson(state);
        byte[] data = json.getBytes(StandardCharsets.UTF_8);
        if (data.length > 8_000_000) throw new IOException("Слишком большой файл экономики");
        StateJson.decode(json);
        Files.createDirectories(path.getParent());
        byte[] previous = null;
        if (Files.exists(path)) {
            if (Files.size(path) > 8_000_000) throw new IOException("Файл экономики изменён извне");
            previous = Files.readAllBytes(path);
            if (expectedDisk != null) {
                if (!Arrays.equals(expectedDisk, previous)) throw new IOException("Файл экономики изменён извне. Закройте мир перед редактированием.");
                // previous equals the bytes already validated on load/save; no need to parse again.
            } else {
                StateJson.decode(decodeUtf8(previous));
            }
        } else if (expectedDisk != null) throw new IOException("Файл экономики удалён во время игры; сброс запрещён");
        checkpoint.before(Stage.WRITE_TEMP);
        writeForced(sibling(".tmp"), data);
        if (previous != null) {
            checkpoint.before(Stage.BACKUP);
            writeForced(sibling(".bak.tmp"), previous);
            replace(sibling(".bak.tmp"), sibling(".bak"));
        }
        checkpoint.before(Stage.PUBLISH);
        replace(sibling(".tmp"), path);
        // Nothing after publication is allowed to throw: callers may roll back inventory on failure.
        expectedDisk = data;
        try (FileChannel dir = FileChannel.open(path.getParent(), READ)) { dir.force(true); }
        catch (Exception ignored) { /* Directory fsync is platform-dependent. */ }
    }
    private static String decodeUtf8(byte[] bytes) throws IOException {
        return StandardCharsets.UTF_8.newDecoder().onMalformedInput(java.nio.charset.CodingErrorAction.REPORT)
            .onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString();
    }
    private static void writeForced(Path p, byte[] bytes) throws IOException {
        try (FileChannel channel = FileChannel.open(p, CREATE, TRUNCATE_EXISTING, WRITE)) {
            ByteBuffer b = ByteBuffer.wrap(bytes); while (b.hasRemaining()) channel.write(b); channel.force(true);
        }
    }
    private static void replace(Path from, Path to) throws IOException {
        try { Files.move(from, to, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE); }
        catch (AtomicMoveNotSupportedException ex) { throw new IOException("Файловая система не поддерживает атомарную замену. Торговля остановлена вместо небезопасной перезаписи.", ex); }
    }
}
