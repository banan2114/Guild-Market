package ru.arena.guildmarket.economy;

import java.util.*;

/** Guild warehouses: one stock ledger per good for the three real inflow channels —
 * instant guild buyback, NPC purchases of player lots and contract deliveries — and one
 * outflow channel: player purchases of NPC offers. NPC buyers taking NPC offers is internal
 * churn of the simulated economy and is NOT counted again (background consumption already
 * models it). Background consumption plus external supply relax stock toward the normal
 * level, so an idle world neither starves nor floods. Fully deterministic: consumes no RNG.
 *
 * <p>Accepted contracts reserve capacity; a promise to the player is never cancelled by a
 * filling warehouse. The ledger invariant {@code 0 <= stock && stock + reserved <= capacity}
 * holds at all times. With {@code warehousesEnabled=false} the ledger still runs (saturating
 * at capacity) but applies no price/demand/capacity effects, restoring 0.2.1 market behaviour.
 * Stock is fractional units; money remains integer hundredths elsewhere. */
public final class Warehouses {
    /** Normal stock ≈ one market day of background consumption. */
    public static final int TARGET_HOURS = 24;
    /** Hard capacity ≈ three market days; intake never exceeds it minus reservations. */
    public static final int CAPACITY_HOURS = 72;
    /** Hourly external supply corrects this fraction of the gap to the normal level. */
    public static final double SUPPLY_REVERSION = .08;
    public static final double DEFICIT_BELOW = .6;
    public static final double SURPLUS_ABOVE = 1.6;
    private static final double EPS = 1e-6;
    private final MarketEngine e;
    public Warehouses(MarketEngine engine){e=engine;}

    public int target(String item){return e.good(item).liquidity()*TARGET_HOURS;}
    public int capacity(String item){return e.good(item).liquidity()*CAPACITY_HOURS;}
    public double stock(String item){return e.state.warehouseStock.getOrDefault(item,(double)target(item));}
    public int reserved(String item){return e.state.warehouseReserved.getOrDefault(item,0);}
    /** Stock relative to the normal level: 1.0 is normal, 0 empty, 3 full. */
    public double ratio(String item){return stock(item)/target(item);}
    public int freeSpace(String item){return (int)Math.max(0,Math.floor(capacity(item)-reserved(item)-stock(item)+EPS));}
    /** Space limit applied to guild intake; unlimited when the experiment is disabled. */
    public int intakeLimit(String item){return e.config.warehousesEnabled?freeSpace(item):Integer.MAX_VALUE;}

    /** Marginal utility of the next batch: a fuller warehouse pays less for it. Exactly 1.0 at normal. */
    public double utility(String item){return e.config.warehousesEnabled?Math.clamp(1+.15*(1-ratio(item)),.70,1.15):1;}
    /** NPC demand multiplier. Exactly 1.0 at normal, 1.5 empty, 0.5 full. */
    public double demandFactor(String item){return e.config.warehousesEnabled?Math.clamp(1+.5*(1-ratio(item)),.5,1.5):1;}
    /** Smooth fundamental-price multiplier. Exactly 1.0 at normal; movement/price clamps stay in force. */
    public double fundamentalFactor(String item){return e.config.warehousesEnabled?Math.clamp(1+.25*(1-ratio(item)),.75,1.25):1;}

    /** Once per market hour, before prices are recomputed. Consumption returns demand;
     * external supply answers the gap to normal, never eating contract reservations. */
    public void advance(){
        var le=e.longEvents();
        for(var g:e.config.goods){
            String id=g.id();int target=target(id),cap=capacity(id);
            double base=g.liquidity();
            // Long-term events shift the real flows; the supply response to a deficit is constrained
            // by the same event (suppliers cannot deliver through a collapse), so stock drains gradually.
            double sf=le.supplyFactor(id),cf=le.consumptionFactor(id);
            // Derived demand (stage 4): metal smelting burns extra fuel; one-way, capped, inert when disabled.
            double consumption=base*cf*e.elasticity().consumptionMultiplier(id);
            double reversion=(target-stock(id))*SUPPLY_REVERSION;
            if(reversion>0)reversion*=Math.min(1.0,sf);
            double supply=base*sf+reversion;
            e.state.warehouseStock.put(id,Math.clamp(stock(id)+supply-consumption,0,cap-reserved(id)));
        }
    }
    /** Single entry point for real goods entering guild stock; saturates at free capacity. */
    public void intake(String item,int count){
        if(count<1)return;
        e.state.warehouseStock.put(item,Math.clamp(stock(item)+count,0,capacity(item)-reserved(item)));
    }
    /** Real goods leaving to a player. Floors at zero: offers may draw on incoming supply. */
    public void outtake(String item,int count){
        if(count<1)return;
        e.state.warehouseStock.put(item,Math.max(0,stock(item)-count));
    }
    public void reserve(String item,int count){e.state.warehouseReserved.put(item,reserved(item)+count);}
    public void releaseReservation(String item,int count){e.state.warehouseReserved.put(item,Math.max(0,reserved(item)-count));}
    /** A delivery converts reserved capacity into actual stock exactly once. */
    public void deliverReserved(String item,int count){releaseReservation(item,count);intake(item,count);}

    public record Status(String label,String note){}
    public Status status(String item){
        double r=ratio(item);
        String label=r<DEFICIT_BELOW?"Дефицит":r>SURPLUS_ABOVE?"Избыток":"Нормальные запасы";
        String note=r<DEFICIT_BELOW?"Расход обгоняет поставки: гильдии охотнее скупают товар, спрос NPC выше."
            :r>SURPLUS_ABOVE?"Склады заполнены: скупка дешевле, спрос NPC ниже; расход постепенно вернёт спрос."
            :"Поставки и расход уравновешены около нормы.";
        int res=reserved(item);
        if(res>0)note+=" Под принятые контракты зарезервировано "+res+" шт.";
        if(!e.config.warehousesEnabled)note="Складской учёт отключён в настройках: цены и спрос не зависят от запасов. "+note;
        return new Status(label,note);
    }

    /** Additive migration from schema 2: reservations are derived from accepted contracts,
     * stock starts at the normal level bounded by free capacity. Assets are never reset. */
    public void migrate(){
        for(var g:e.config.goods){
            String id=g.id();int cap=capacity(id);
            int res=e.state.contracts.stream().filter(c->!c.owner.isEmpty()&&c.item.equals(id)).mapToInt(c->c.count-c.delivered).sum();
            e.state.warehouseReserved.put(id,res);
            e.state.warehouseStock.put(id,(double)Math.min(target(id),cap-res));
        }
    }
    /** Additive fill for a fresh schema-3 state or an expanded catalogue; never overwrites. */
    public void fillMissing(){
        for(var g:e.config.goods){
            String id=g.id();
            e.state.warehouseReserved.putIfAbsent(id,0);
            e.state.warehouseStock.putIfAbsent(id,(double)Math.min(target(id),capacity(id)-reserved(id)));
        }
    }
    public void validate(){
        if(e.state.warehouseStock==null||e.state.warehouseReserved==null
            ||e.state.warehouseStock.size()!=e.config.goods.size()||e.state.warehouseReserved.size()!=e.config.goods.size())
            throw new IllegalArgumentException("Склады не соответствуют каталогу");
        Map<String,Integer> expected=new HashMap<>();
        for(var c:e.state.contracts)if(!c.owner.isEmpty())expected.merge(c.item,c.count-c.delivered,Integer::sum);
        for(var g:e.config.goods){
            String id=g.id();Double s=e.state.warehouseStock.get(id);Integer r=e.state.warehouseReserved.get(id);
            if(s==null||r==null||!Double.isFinite(s)||s<0||r<0||r>capacity(id)||s+r>capacity(id)+EPS)
                throw new IllegalArgumentException("Повреждённые складские запасы");
            if(r!=expected.getOrDefault(id,0).intValue())
                throw new IllegalArgumentException("Резерв складов не совпадает с принятыми контрактами");
        }
    }
}
