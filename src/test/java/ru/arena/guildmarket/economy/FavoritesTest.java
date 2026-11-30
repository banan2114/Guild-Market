package ru.arena.guildmarket.economy;

import org.junit.jupiter.api.Test;
import ru.arena.guildmarket.*;
import java.io.IOException;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class FavoritesTest {
    static final String W="minecraft:wheat";
    MarketEngine fresh(){return new MarketEngine(new MarketConfig(),new MarketState());}
    @Test void targetStateIsIdempotentAndIsolatedByOwner(){var e=fresh();e.favorite("a",W,true);e.favorite("a",W,true);assertEquals(List.of(W),e.account("a").favorites);assertTrue(e.account("b").favorites.isEmpty());e.favorite("a",W,false);e.favorite("a",W,false);assertTrue(e.account("a").favorites.isEmpty());}
    @Test void oldAccountsWithoutFavoritesMigrateToEmpty()throws Exception{var e=fresh();e.account("a");var tree=StateJson.parse(MarketStore.GSON.toJson(e.state)).getAsJsonObject();tree.getAsJsonObject("accounts").getAsJsonObject("a").remove("favorites");var restored=new MarketEngine(e.config,StateJson.decode(tree.toString()));assertTrue(restored.account("a").favorites.isEmpty());assertEquals(50000,restored.account("a").cash);}
    @Test void nullWrongTypeAndDuplicateFavoritesAreRejected()throws Exception{for(String bad:new String[]{"null","42","[12]","[\"minecraft:wheat\",\"minecraft:wheat\"]"}){var e=fresh();e.account("a");var tree=StateJson.parse(MarketStore.GSON.toJson(e.state)).getAsJsonObject();tree.getAsJsonObject("accounts").getAsJsonObject("a").add("favorites",StateJson.parse(bad));assertThrows(IOException.class,()->StateJson.decode(tree.toString()));}}
    @Test void unknownItemsAreRejected(){var e=fresh();assertThrows(IllegalArgumentException.class,()->e.favorite("a","minecraft:bedrock",true));assertTrue(e.state.accounts.isEmpty());e.account("a").favorites.add("minecraft:bedrock");assertThrows(IllegalArgumentException.class,e::validateState);}
    @Test void favoriteChangeIsStagedAndFailureDoesNotAffectLiveList(){var e=fresh();e.account("a");assertThrows(IOException.class,()->MarketTransactions.execute(e,0,()->List.of(0),ArrayList::new,(s,i)->{s.favorite("a",W,true);return 1;},i->{},s->{throw new IOException("disk");}));assertTrue(e.account("a").favorites.isEmpty());}
    @Test void filterFindsOnlyFavoriteRows(){var yes=new MarketView.Row(W,"Пшеница","farm",120,2400,84,72,1500000,0,0,0,List.of(120L),true);var no=new MarketView.Row("minecraft:coal","Уголь","mine",300,6000,210,72,1500000,1,0,0,List.of(300L),false);assertEquals(List.of(yes),MarketUiModel.filter(List.of(yes,no),"пше",MarketUiModel.Filter.FAVORITES,MarketUiModel.Sort.CATALOG));assertTrue(MarketUiModel.filter(List.of(yes,no),"уголь",MarketUiModel.Filter.FAVORITES,MarketUiModel.Sort.CATALOG).isEmpty());}
}
