package ru.arena.guildmarket.economy;

import java.util.*;
import java.util.function.Function;

/** Item-specific and bulk collection share exactly the same tested transfer path. */
public final class MailboxTransfers {
    private MailboxTransfers() {}
    public record Receipt(int delivered, int remaining, Map<String,Integer> items) {}
    public static <S> Receipt claim(MarketEngine engine,String owner,List<S> inventory,String onlyItem,int limit,
                                    Function<String,S> template,InventoryOps.Stacks<S> stacks) {
        if (limit < 1 || (onlyItem != null && limit > 64)) throw new IllegalArgumentException("Получение одного товара: от 1 до 64");
        if (onlyItem != null) engine.good(onlyItem);
        var account=engine.account(owner);Map<String,Integer> delivered=new LinkedHashMap<>();int total=0;
        for (var entry:new LinkedHashMap<>(account.mailbox).entrySet()) {
            if (onlyItem!=null&&!onlyItem.equals(entry.getKey())) continue;
            int left=Math.min(entry.getValue(),limit-total);
            while(left>0) {
                S sample=template.apply(entry.getKey());int batch=Math.min(left,Math.min(64,stacks.max(sample)));
                S incoming=stacks.copy(sample,batch);
                int n=InventoryOps.insert(inventory,incoming,stacks);
                if(n==0)break;
                engine.acknowledgeMail(owner,entry.getKey(),n);delivered.merge(entry.getKey(),n,Integer::sum);total+=n;left-=n;
            }
            if(total>=limit)break;
        }
        if(total>0) {
            StringJoiner names=new StringJoiner(", ");int shown=0;
            for(var entry:delivered.entrySet()) { if(shown++==3)break;names.add(engine.good(entry.getKey()).name()+" × "+entry.getValue()); }
            engine.log(account,"Почта: получено "+total+" шт. · "+names+(delivered.size()>3?" и ещё "+(delivered.size()-3)+" видов":""));
        }
        return new Receipt(total,account.mailbox.values().stream().mapToInt(Integer::intValue).sum(),Map.copyOf(delivered));
    }
}
