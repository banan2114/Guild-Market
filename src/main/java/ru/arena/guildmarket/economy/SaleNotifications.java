package ru.arena.guildmarket.economy;

import java.util.*;

/** Transient events are emitted only for player auctions; the persistent journal is the source of history. */
public final class SaleNotifications {
    private SaleNotifications() {}
    public record Sale(String owner,String item,String name,int count,long net) {}
    public record Summary(String owner,int count,long net,String chat,String overlay) {}
    public static List<Summary> summarize(List<Sale> sales) {
        Map<String,List<Sale>> owners=new LinkedHashMap<>();
        for(var sale:sales)owners.computeIfAbsent(sale.owner(),id->new ArrayList<>()).add(sale);
        List<Summary> result=new ArrayList<>();
        for(var group:owners.entrySet()) {
            Map<String,Integer> items=new LinkedHashMap<>();int count=0;long net=0;
            for(var sale:group.getValue()){items.merge(sale.name(),sale.count(),Integer::sum);count+=sale.count();net+=sale.net();}
            StringJoiner detail=new StringJoiner(", ");int shown=0;
            for(var item:items.entrySet()){if(shown++==2)break;detail.add(item.getKey()+" × "+item.getValue());}
            String extra=items.size()>2?", ещё "+(items.size()-2)+" видов":"";
            result.add(new Summary(group.getKey(),count,net,"Биржа: продано "+detail+extra+". +"+MarketEngine.money(net)+" после налога. Подробности — «История».",
                "Биржа: +"+MarketEngine.money(net)+" · продано "+count+" шт."));
        }
        return List.copyOf(result);
    }
}
