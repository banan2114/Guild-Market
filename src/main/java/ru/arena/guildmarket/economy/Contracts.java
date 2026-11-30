package ru.arena.guildmarket.economy;

import java.util.*;
import static ru.arena.guildmarket.economy.MarketState.*;

/** Four public daily offers, at most two accepted per owner. Full reward is reserved at acceptance.
 * Partial deliveries pay a fixed integer unit price. Unspent old-day reserves are retired, never
 * added to a later day's fresh budget. No acceptance fee, sales tax, debt or failure penalty.
 *
 * <p>Every seventh generated contract (id % 7 == 3) is a <b>bulk</b> (крупный заказ): batch ×1.6,
 * same unit price — no price inflation — accepting it requires reputation «Свой» in that guild. */
public final class Contracts {
    public static final int ACTIVE_LIMIT=2;
    private static final List<String> SECTORS=List.of("farm","mine","build","wild");
    private final MarketEngine e;
    public Contracts(MarketEngine engine){e=engine;}
    public void initialize(){if(e.state.contractDay==-1)advance();}
    public void advance(){
        long day=e.state.hour/24;boolean refresh=e.state.contractDay!=day;
        if(refresh){e.state.contractDay=day;for(String sector:SECTORS)e.state.contractFunds.put(sector,e.config.contractBudget);}
        var it=e.state.contracts.iterator();
        while(it.hasNext()){
            Contract c=it.next();
            if(c.expires>e.state.hour&&(!c.owner.isEmpty()||!refresh))continue;
            if(!c.owner.isEmpty()){
                release(c);
                e.log(e.account(c.owner),"Контракт #"+c.id+" истёк: "+e.good(c.item).name()+", сдано "+c.delivered+"/"+c.count+". Выплаченное сохранено, штрафа нет.");
            }
            it.remove();
        }
        if(refresh&&e.config.contractsEnabled)generate();
    }
    private void generate(){
        for(String sector:SECTORS){
            var candidates=e.config.goods.stream().filter(g->g.sector().equals(sector)&&e.quote(g.id()).price<=e.config.contractBudget/2).toList();
            // A settlement's needs are covered by contracts: bias the build board to its materials.
            if(sector.equals("build")&&e.longEvents().settlementActive()){
                var biased=candidates.stream().filter(g->LongEvents.BUILD_MATERIALS.contains(g.id())).toList();
                if(!biased.isEmpty())candidates=biased;
            }
            if(candidates.isEmpty())continue;
            var g=candidates.get((int)(random()*candidates.size()));
            long unit=Math.max(1,Math.round(e.quote(g.id()).price*(e.config.contractRewardMin+random()*(e.config.contractRewardMax-e.config.contractRewardMin))));
            int count=(int)Math.min(Math.min(512,Math.max(16,g.liquidity()*8)),e.config.contractBudget/unit);
            if(count<1)continue;
            Contract c=new Contract();c.id=e.state.nextId++;c.item=g.id();c.sector=sector;c.unitPrice=unit;
            if(c.id%7==3){c.bulk=true;count=(int)Math.min(Math.min(512,Math.max(1,Math.round(count*1.6))),e.config.contractBudget/unit);if(count<1)continue;}
            c.count=count;c.expires=(e.state.contractDay+1)*24;
            e.state.contracts.add(c);
        }
    }
    private double random(){long x=e.state.contractRandomState;if(x==0)x=7153291L;x^=x<<13;x^=x>>>7;x^=x<<17;e.state.contractRandomState=x;return (x>>>11)*0x1.0p-53;}
    public Contract find(long id){return e.state.contracts.stream().filter(c->c.id==id).findFirst().orElseThrow(()->new IllegalArgumentException("Контракт уже закрыт. Обновите список."));}
    public void accept(String owner,long id){
        if(!e.config.contractsEnabled)throw new IllegalArgumentException("Новые контракты отключены в настройках");
        Contract c=find(id);
        if(!c.owner.isEmpty()||c.expires<=e.state.hour)throw new IllegalArgumentException("Заказ уже принят или истёк");
        if(c.bulk&&Reputation.tier(e.account(owner),c.sector)<Reputation.BULK_TIER)
            throw new IllegalArgumentException("Крупный заказ: нужна репутация «Свой» в гильдии «"+MarketEngine.sectorName(c.sector)+"»");
        if(e.state.contracts.stream().filter(v->owner.equals(v.owner)).count()>=ACTIVE_LIMIT)throw new IllegalArgumentException("Не более двух активных контрактов");
        long reserve=c.unitPrice*c.count;long funds=e.state.contractFunds.get(c.sector);
        if(funds<reserve)throw new IllegalArgumentException("Не хватает бюджета контрактов гильдии");
        // Capacity is reserved up front so a filling warehouse can never cancel a promise.
        if(e.warehouses().freeSpace(c.item)<c.count)throw new IllegalArgumentException("Склады гильдии переполнены: заказ не помещается. Освободите место сбытом или возьмите другой заказ.");
        e.account(owner);e.state.contractFunds.put(c.sector,funds-reserve);c.owner=owner;c.acceptedDay=e.state.contractDay;c.expires=e.state.hour+e.config.contractLifetimeHours;
        e.warehouses().reserve(c.item,c.count);
        e.log(e.account(owner),"Контракт #"+c.id+" принят: "+e.good(c.item).name()+" × "+c.count+", по "+MarketEngine.money(c.unitPrice)+". Оплата зарезервирована.");
    }
    public long checkDelivery(String owner,long id,String item,int count,long expectedPrice){
        Contract c=find(id);
        if(!owner.equals(c.owner)||c.owner.isEmpty())throw new IllegalArgumentException("Это не ваш активный контракт");
        if(c.expires<=e.state.hour)throw new IllegalArgumentException("Срок контракта истёк");
        if(!c.item.equals(item)||c.unitPrice!=expectedPrice)throw new IllegalArgumentException("Условия контракта изменились");
        if(count<1||count>64||count>c.count-c.delivered)throw new IllegalArgumentException("Сдайте 1–64 предмета, не больше остатка заказа");
        long pay=c.unitPrice*count;
        if(e.account(owner).cash>MarketEngine.MAX_CASH-pay)throw new IllegalArgumentException("Лимит кошелька");
        return pay;
    }
    public long deliver(String owner,long id,String item,int count,long expectedPrice){
        long pay=checkDelivery(owner,id,item,count,expectedPrice);Contract c=find(id);
        e.account(owner).cash+=pay;c.delivered+=count;
        Analytics.earnContract(e.account(owner),pay);
        Analytics.guildContract(e.state,c.sector,pay);
        if(c.delivered==c.count)Analytics.contractCompleted(e.account(owner));
        e.warehouses().deliverReserved(item,count);
        Reputation.adjust(e.account(owner),c.sector,Math.max(1,count/16),e);
        e.log(e.account(owner),"Контракт #"+c.id+": сдано "+count+" "+e.good(item).name()+", +"+MarketEngine.money(pay)+"; всего "+c.delivered+"/"+c.count+(c.delivered==c.count?". Выполнен.":"."));
        if(c.delivered==c.count)e.state.contracts.remove(c);
        return pay;
    }
    public void abandon(String owner,long id){
        Contract c=find(id);if(!owner.equals(c.owner)||c.owner.isEmpty())throw new IllegalArgumentException("Это не ваш контракт");
        release(c);e.state.contracts.remove(c);
        e.log(e.account(owner),"Контракт #"+id+" прекращён: "+e.good(c.item).name()+", сдано "+c.delivered+"/"+c.count+". Выплаченное сохранено, штрафа нет.");
    }
    private void release(Contract c){
        e.warehouses().releaseReservation(c.item,c.count-c.delivered);
        if(c.acceptedDay==e.state.contractDay){long unused=c.unitPrice*(c.count-c.delivered);e.state.contractFunds.compute(c.sector,(s,f)->Math.min(e.config.contractBudget,f+unused));}
    }
    public void validate(Set<Long> ids){
        if(e.state.contractDay<0||e.state.contractDay>e.state.hour/24||e.state.contractFunds==null||e.state.contracts==null||e.state.contracts.size()>4096)throw new IllegalArgumentException("Повреждённые контракты");
        for(String sector:SECTORS){Long funds=e.state.contractFunds.get(sector);if(funds==null||funds<0||funds>100_000_000)throw new IllegalArgumentException("Повреждённый бюджет контрактов");}
        Map<String,Integer> accepted=new HashMap<>();Set<String> publicSectors=new HashSet<>();
        for(var c:e.state.contracts){
            if(c==null||c.id<1||c.id>=e.state.nextId||!ids.add(c.id)||c.owner==null||c.owner.length()>64||c.expires<1||c.expires>Long.MAX_VALUE-1000||c.count<1||c.count>512||c.delivered<0||c.delivered>=c.count||c.unitPrice<1||c.unitPrice>200_000_000||!e.good(c.item).sector().equals(c.sector))throw new IllegalArgumentException("Повреждённый контракт");
            if(c.owner.isEmpty()){
                if(c.delivered!=0||c.acceptedDay!=-1||!publicSectors.add(c.sector))throw new IllegalArgumentException("Повреждённый публичный заказ");
            }else if(!e.state.accounts.containsKey(c.owner)||c.acceptedDay<0||c.acceptedDay>e.state.contractDay||accepted.merge(c.owner,1,Integer::sum)>ACTIVE_LIMIT)throw new IllegalArgumentException("Повреждённый владелец контракта");
        }
    }
}
