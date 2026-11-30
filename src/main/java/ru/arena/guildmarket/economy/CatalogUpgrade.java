package ru.arena.guildmarket.economy;

import com.google.gson.JsonObject;
import java.util.*;

/** Append to legacy default-ID catalogues only; preserve all user overrides on existing rows.
 * A deliberately custom catalogue is never silently replaced or expanded. */
public final class CatalogUpgrade {
    private CatalogUpgrade() {}
    public static boolean apply(MarketConfig config,JsonObject original){
        if(original.has("catalogEdition")||!original.has("goods"))return false;
        var defaults=MarketConfig.defaults();Set<String> legacy=new HashSet<>(defaults.subList(0,40).stream().map(MarketConfig.Good::id).toList());
        if(config.goods==null||config.goods.size()!=40||!new HashSet<>(config.goods.stream().map(MarketConfig.Good::id).toList()).equals(legacy))return false;
        config.goods=new ArrayList<>(config.goods);config.goods.addAll(defaults.subList(40,defaults.size()));config.catalogEdition=2;return true;
    }
}
