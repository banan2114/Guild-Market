package ru.arena.guildmarket.economy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ru.arena.guildmarket.MarketStore;
import java.nio.file.*;
import static org.junit.jupiter.api.Assertions.*;

class MarketStoreTest {
    @TempDir Path dir;
    @Test void atomicRoundTripAndPreviousSnapshotBackup() throws Exception {
        Path p = dir.resolve("data/guildmarket.json"); var store = new MarketStore(p);
        var e = new MarketEngine(new MarketConfig(), store.load());
        e.account("a").cash = 12345; store.save(e.state);
        e.account("a").cash = 54321; store.save(e.state);
        assertEquals(54321, store.load().accounts.get("a").cash);
        var previous = new MarketStore(p.resolveSibling("guildmarket.json.bak")).load();
        assertEquals(12345, previous.accounts.get("a").cash);
        assertFalse(Files.exists(p.resolveSibling("guildmarket.json.tmp")));
    }
    @Test void emptyOrPartialJsonNeverCreatesNewWallet() throws Exception {
        Path p = dir.resolve("guildmarket.json"); var store = new MarketStore(p);
        for (String broken : new String[]{"", "{}", "[]", "null", "{\"schema\":1}", "{\"schema\":null}"}) {
            Files.writeString(p, broken);
            assertThrows(Exception.class, store::load, broken);
            assertEquals(broken, Files.readString(p));
        }
    }
    @Test void missingPrimaryWithBackupIsNotANewWorld() throws Exception {
        Path p = dir.resolve("guildmarket.json"); var store = new MarketStore(p);
        Files.writeString(p.resolveSibling("guildmarket.json.bak"), "{}");
        assertThrows(Exception.class, store::load);
        assertFalse(Files.exists(p));
    }
    @Test void escrowCashMailAndFractionalHourSurviveDisk() throws Exception {
        Path p = dir.resolve("guildmarket.json"); var store = new MarketStore(p);
        var c = new MarketConfig(); c.npcBuyers = false;
        var e = new MarketEngine(c, new MarketState());
        var a = e.account("a"); var o = e.list("a", "minecraft:wheat", 64, 110);
        a.mailbox.put("minecraft:coal", 17); e.state.tickRemainder = 733;
        store.save(e.state);
        var r = new MarketEngine(c, store.load());
        assertEquals(o.id, r.state.orders.getFirst().id); assertEquals(64, r.state.orders.getFirst().count);
        assertEquals(a.cash, r.account("a").cash); assertEquals(17, r.account("a").mailbox.get("minecraft:coal"));
        assertEquals(733, r.state.tickRemainder);
    }
}
