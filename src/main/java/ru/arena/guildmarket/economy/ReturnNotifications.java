package ru.arena.guildmarket.economy;

import java.util.*;

/** Expiry events are transient: notify only after the new mailbox state has been saved. */
public final class ReturnNotifications {
    private ReturnNotifications() {}
    public record Return(String owner,String item,String name,int count) {}
    public record Summary(String owner,int count,String chat,String overlay) {}
    public static List<Summary> summarize(List<Return> events){
        Map<String,List<Return>> grouped=new LinkedHashMap<>();
        for(var event:events)grouped.computeIfAbsent(event.owner(),id->new ArrayList<>()).add(event);
        List<Summary> result=new ArrayList<>();
        for(var group:grouped.entrySet()){
            Map<String,Integer> items=new LinkedHashMap<>();int count=0;
            for(var event:group.getValue()){items.merge(event.name(),event.count(),Integer::sum);count+=event.count();}
            StringJoiner names=new StringJoiner(", ");int shown=0;
            for(var item:items.entrySet()){if(shown++==2)break;names.add(item.getKey()+" × "+item.getValue());}
            String extra=items.size()>2?", ещё "+(items.size()-2)+" видов":"";
            result.add(new Summary(group.getKey(),count,"Биржа: срок лотов истёк. В почту возвращены "+names+extra+". Можно забрать или выставить снова; новая комиссия оплачивается отдельно.","Биржа: возврат в почту · "+count+" шт."));
        }
        return List.copyOf(result);
    }
}
