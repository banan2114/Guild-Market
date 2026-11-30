package ru.arena.guildmarket.economy;

import com.google.gson.JsonObject;
import java.util.*;

/** Append to legacy default-ID catalogues only; preserve all user overrides on existing rows.
 * A deliberately custom catalogue is never silently replaced or expanded.
 * Chain: 40 legacy ids → full defaults (edition 3); edition 2 (exact 120 default ids, any per-row overrides) → append 8 (edition 3). */
public final class CatalogUpgrade {
    private CatalogUpgrade() {}
    public static boolean apply(MarketConfig config,JsonObject original){
        var defaults=MarketConfig.defaults();
        if(original.has("catalogEdition")){
            // Explicit edition declared by the file itself: only the 2 → 3 extension for the 120-good default id set.
            int edition=original.get("catalogEdition").isJsonPrimitive()?original.get("catalogEdition").getAsInt():-1;
            if(edition==2 && hasIdSet(config.goods,new HashSet<>(defaults.subList(0,120).stream().map(MarketConfig.Good::id).toList()))) {
                config.goods=new ArrayList<>(config.goods);config.goods.addAll(defaults.subList(120,defaults.size()));config.catalogEdition=3;return true;
            }
            return false;
        }
        if(!original.has("goods"))return false;
        // Legacy pre-edition file: any per-row overrides OK, id set must be the original 40.
        if(config.goods==null||config.goods.size()!=40)return false;
        Set<String> legacy=new HashSet<>(defaults.subList(0,40).stream().map(MarketConfig.Good::id).toList());
        if(!new HashSet<>(config.goods.stream().map(MarketConfig.Good::id).toList()).equals(legacy))return false;
        config.goods=new ArrayList<>(config.goods);config.goods.addAll(defaults.subList(40,defaults.size()));config.catalogEdition=3;return true;
    }
    private static boolean hasIdSet(List<MarketConfig.Good> goods,Set<String> expected){
        if(goods==null||goods.size()!=expected.size())return false;
        return new HashSet<>(goods.stream().map(MarketConfig.Good::id).toList()).equals(expected);
    }
}
