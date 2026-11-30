package ru.arena.guildmarket.economy;

import java.math.*;
import java.util.*;

/** Compare consecutive hourly samples, never screen-open timestamps or individual sellers. */
public final class PriceTrend {
    private PriceTrend(){}
    public static Long previous(List<Long> history){return history==null||history.size()<2?null:history.get(history.size()-2);}
    public static String label(long price,List<Long> history){
        Long old=previous(history);if(old==null||old<=0)return "Нет данных";
        BigDecimal change=BigDecimal.valueOf(price).subtract(BigDecimal.valueOf(old)).multiply(BigDecimal.valueOf(100)).divide(BigDecimal.valueOf(old),1,RoundingMode.HALF_UP);
        if(change.signum()==0)return price==old?"— 0,0%":price>old?"▲ <0,1%":"▼ <0,1%";
        return (change.signum()>0?"▲ +":"▼ ")+change.toPlainString().replace('.',',')+"%";
    }
    public static int direction(long price,List<Long> history){Long p=previous(history);return p==null?0:Long.compare(price,p);}
    public static String tooltip(long price,List<Long> history){Long p=previous(history);return "Рыночный ориентир: "+MarketEngine.money(price)+"\n"+(p==null?"Нет данных: нужен ещё один игровой час биржи.":label(price,history)+" за предыдущий игровой час биржи.\nПредыдущая цена: "+MarketEngine.money(p))+"\nЦена конкретного продавца может отличаться.";}
}
