package ru.arena.guildmarket.economy;

import java.util.*;
import ru.arena.guildmarket.economy.MarketState.Order;

/** Observations of the CURRENT book, not a fabricated explanation of previous RNG outcomes. */
public final class OrderDiagnostics {
    private OrderDiagnostics() {}
    public record Status(String label,String details) {}
    public static Status inspect(MarketEngine engine,Order order){
        List<String> reasons=new ArrayList<>();String label="Ожидает спроса";
        if(order.expires<=engine.state.hour){
            return new Status("Ожидает возврата","Срок истёк. Почта переполнена; остаток остаётся в резерве. Освободите почту: повтор на следующем шаге.");
        }
        if(!engine.config.npcBuyers)return new Status("Покупатели выключены","NPC-покупатели отключены. В одиночной игре лот не продастся, пока их не включить. Можно снять в почту.");
        long quote=engine.quote(order.item).price;
        if(order.unitPrice>Math.round(quote*MarketEngine.NPC_WILLINGNESS_MAX)){
            label="Цена выше спроса";reasons.add("Цена выше текущего максимума спроса NPC. Снижение требует снятия и нового размещения с комиссией.");
        }else if(order.unitPrice>Math.round(quote*MarketEngine.NPC_WILLINGNESS_MIN)){
            label="Цена зависит от спроса";reasons.add("Цена в случайном диапазоне спроса: покупка не гарантирована.");
        }
        if(engine.state.buyerFunds<order.unitPrice){label="Не хватает бюджета";reasons.add("Бюджета NPC сейчас не хватит на 1 шт. Пополнение — каждые 24 рыночных часа.");}
        if(engine.config.warehousesEnabled){
            var w=engine.warehouses();
            if(w.freeSpace(order.item)<=0){label="Склад переполнен";reasons.add("Склады гильдии заполнены этим товаром: новые партии не примут, пока расход не освободит место. Резерв принятых контрактов не затрагивается.");}
            else if(w.ratio(order.item)>Warehouses.SURPLUS_ABOVE){if(label.equals("Ожидает спроса"))label="Спрос снижен";reasons.add("Запасы гильдии выше нормы: спрос NPC снижен, мгновенная скупка дешевле.");}
            else if(w.ratio(order.item)<Warehouses.DEFICIT_BELOW){reasons.add("Запасы гильдии ниже нормы: спрос NPC повышен, скупка выгоднее.");}
        }
        if(engine.state.accounts.get(order.owner).cash>MarketEngine.MAX_CASH-(order.unitPrice-TradeMath.roundedCharge(order.unitPrice,engine.config.salesTax))){label="Лимит кошелька";reasons.add("Кошелёк близок к лимиту; выручка может не поместиться.");}
        long npcs=engine.config.npcListings?engine.state.offers.stream().filter(o->o.item.equals(order.item)&&o.expires>engine.state.hour&&(o.unitPrice<order.unitPrice||o.unitPrice==order.unitPrice&&o.id<order.id)).count():0;
        long lots=engine.state.orders.stream().filter(o->o.item.equals(order.item)&&o.expires>engine.state.hour&&(o.unitPrice<order.unitPrice||o.unitPrice==order.unitPrice&&o.id<order.id)).count();
        if(npcs+lots>0){if(label.equals("Ожидает спроса")||label.equals("Цена зависит от спроса"))label="Есть конкуренция";reasons.add("Впереди по цене/очереди: NPC-предложений — "+npcs+", лотов — "+lots+". Они делят тот же спрос.");}
        reasons.add("Проверка на следующем шаге. Спрос ограничен. Это текущие условия, не причина прошлых непродаж и не прогноз.");
        return new Status(label,String.join("\n",reasons));
    }
    public static String text(MarketEngine engine,Order order){var s=inspect(engine,order);return s.label()+"\n"+s.details();}
}
