package ru.arena.guildmarket.economy;

import com.google.gson.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ru.arena.guildmarket.*;
import java.io.IOException;
import java.nio.file.*;
import static org.junit.jupiter.api.Assertions.*;

class StorageReliabilityTest {
    @TempDir Path dir;
    private MarketEngine fresh(){var e=new MarketEngine(new MarketConfig(),new MarketState());e.account("a");return e;}
    private JsonObject json(MarketEngine e){return MarketStore.GSON.toJsonTree(e.state).getAsJsonObject();}
    @Test void eachWriteFailureLeavesPrimaryReadableAndWalletUnchanged() throws Exception {
        for(var stage:MarketStore.Stage.values()){
            Path p=dir.resolve(stage+".json");var e=fresh();var original=new MarketStore(p);original.save(e.state);String before=Files.readString(p);
            var store=new MarketStore(p,s->{if(s==stage)throw new IOException("simulated "+s);});store.load();e.account("a").cash=99999;
            assertThrows(IOException.class,()->store.save(e.state));assertEquals(before,Files.readString(p));assertEquals(50000,new MarketStore(p).load().accounts.get("a").cash);
        }
    }
    @Test void missingWalletMoneyIsNotSilentlyDefaultedToZero() throws Exception {
        Path p=dir.resolve("market.json");var tree=json(fresh());tree.getAsJsonObject("accounts").getAsJsonObject("a").remove("cash");Files.writeString(p,tree.toString());
        assertThrows(IOException.class,()->new MarketStore(p).load());
    }
    @Test void missingMailAndNullQuoteAreNotReconstructed() throws Exception {
        Path p=dir.resolve("market.json");var tree=json(fresh());tree.getAsJsonObject("accounts").getAsJsonObject("a").remove("mailbox");Files.writeString(p,tree.toString());
        assertThrows(IOException.class,()->new MarketStore(p).load());
        tree=json(fresh());tree.getAsJsonObject("quotes").add("minecraft:wheat",JsonNull.INSTANCE);Files.writeString(p,tree.toString());
        assertThrows(IOException.class,()->new MarketStore(p).load());
    }
    @Test void duplicateKeysAndLenientJsonAreRejected() {
        for(String text:new String[]{"{\"cash\":1,\"cash\":2}","{/*comment*/\"a\":1}","{'a':1}","{a:1}","{\"a\":NaN}","{\"a\":1} false"})assertThrows(IOException.class,()->StateJson.parse(text),text);
    }
    @Test void numericStringsFractionalMoneyAndNullRevisionAreRejected() throws Exception {
        Path p=dir.resolve("market.json");
        for(JsonElement invalid:new JsonElement[]{new JsonPrimitive("500"),new JsonPrimitive(1.5),JsonNull.INSTANCE}){
            var t=json(fresh());t.getAsJsonObject("accounts").getAsJsonObject("a").add("cash",invalid);Files.writeString(p,t.toString());assertThrows(IOException.class,()->new MarketStore(p).load());
        }
        var t=json(fresh());t.add("revision",JsonNull.INSTANCE);Files.writeString(p,t.toString());assertThrows(IOException.class,()->new MarketStore(p).load());
    }
    @Test void oldSaveMigratesWithoutResettingMoneyEscrowMailOrRng() throws Exception {
        var e=fresh();e.account("a").mailbox.put("minecraft:coal",17);e.list("a","minecraft:wheat",16,120);e.state.tickRemainder=777;
        var old=json(e);old.remove("revision");Path p=dir.resolve("market.json");Files.writeString(p,old.toString());var store=new MarketStore(p);
        var r=new MarketEngine(e.config,store.load());assertEquals(0,r.state.revision);assertEquals(e.account("a").cash,r.account("a").cash);
        assertEquals(16,r.state.orders.getFirst().count);assertEquals(17,r.account("a").mailbox.get("minecraft:coal"));assertEquals(777,r.state.tickRemainder);assertEquals(e.state.randomState,r.state.randomState);
        store.save(r.state);assertTrue(JsonParser.parseString(Files.readString(p)).getAsJsonObject().has("revision"));
    }
    @Test void externalEditCannotBeOverwrittenOrPoisonPreviousBackup() throws Exception {
        Path p=dir.resolve("market.json");var e=fresh();var store=new MarketStore(p);store.save(e.state);e.account("a").cash=40000;store.save(e.state);
        Path backup=dir.resolve("market.json.bak");String good=Files.readString(backup);Files.writeString(p,"{broken}");
        assertThrows(IOException.class,()->store.save(e.state));assertEquals(good,Files.readString(backup));assertEquals("{broken}",Files.readString(p));
    }
    @Test void evenValidExternalEditOrDeletionStopsLiveWrites() throws Exception {
        Path p=dir.resolve("market.json");var e=fresh();var store=new MarketStore(p);store.save(e.state);String original=Files.readString(p);
        Files.writeString(p,original+"\n");assertThrows(IOException.class,()->store.save(e.state));
        Files.delete(p);assertThrows(IOException.class,()->store.save(e.state));assertFalse(Files.exists(p));
    }
    @Test void orphanedTemporaryFileIsNotTreatedAsFreshWorld() throws Exception {
        Path p=dir.resolve("market.json");Files.writeString(dir.resolve("market.json.tmp"),"partial");assertThrows(IOException.class,()->new MarketStore(p).load());assertFalse(Files.exists(p));
    }
    @Test void excessiveNestingAndUnknownSchemaAreRejected() throws Exception {
        assertThrows(IOException.class,()->StateJson.parse("[".repeat(40)+"1"+"]".repeat(40)));
        var t=json(fresh());t.addProperty("schema",99);Path p=dir.resolve("market.json");Files.writeString(p,t.toString());assertThrows(IOException.class,()->new MarketStore(p).load());
    }
    @Test void malformedUtf8IsNotSilentlyReplaced() throws Exception {
        Path p=dir.resolve("market.json");Files.write(p,new byte[]{'{','"',(byte)0xc3,(byte)0x28,'"',':','1','}'});assertThrows(IOException.class,()->new MarketStore(p).load());
    }
}
