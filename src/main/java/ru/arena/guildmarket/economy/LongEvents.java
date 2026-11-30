package ru.arena.guildmarket.economy;

import java.util.*;

/** Stage-3 long-term events. Unlike the short-term price headline, these change the REAL
 * supply and consumption flows of guild warehouses ({@link Warehouses}), so stock physically
 * depletes or floods and prices react through the existing saturation model — no uncontrolled
 * stacking of price multipliers. Each event has onset / development / recovery phases derived
 * purely from its age in market hours; logging out never skips deadlines because the engine
 * advances hour by hour. Completed events may leave a bounded, persisted residual effect
 * (settlement → permanent extra food consumption; trade route → permanent extra supply).
 *
 * <p>At most {@link #MAX_ACTIVE} events run at once, one per sector and never the same type
 * twice. Spawning is daily after a grace period and consumes the engine RNG only while
 * {@code longEventsEnabled=true}; with the flag off the model is inert and consumes no RNG,
 * restoring 0.3.0 behaviour. News explains the cause but never promises an exact future price. */
public final class LongEvents {
    public static final String MINE_COLLAPSE = "mine_collapse", SETTLEMENT = "settlement", TRADE_ROUTE = "trade_route";
    public static final int MAX_ACTIVE = 2;
    /** No event spawns before this hour, so a fresh world trades calmly first. */
    public static final long GRACE_HOURS = 72;
    public static final double SPAWN_CHANCE = .28;
    /** Limited building-material set consumed by a settlement (all build sector). */
    public static final Set<String> BUILD_MATERIALS = Set.of("minecraft:cobblestone","minecraft:stone","minecraft:oak_log","minecraft:spruce_log","minecraft:glass","minecraft:brick","minecraft:bricks","minecraft:stone_bricks");
    /** Food whose consumption stays elevated after a settlement completes. */
    public static final Set<String> FOOD = Set.of("minecraft:wheat","minecraft:carrot","minecraft:potato","minecraft:bread","minecraft:cooked_beef","minecraft:apple","minecraft:cooked_porkchop","minecraft:cooked_chicken","minecraft:cooked_cod","minecraft:egg","minecraft:sweet_berries","minecraft:beetroot");
    /** Wild goods whose availability a new trade route raises. */
    public static final Set<String> ROUTE_GOODS = Set.of("minecraft:string","minecraft:bone","minecraft:gunpowder","minecraft:ender_pearl","minecraft:slime_ball","minecraft:honeycomb","minecraft:ink_sac","minecraft:spider_eye");
    public static final double FOOD_RESIDUAL_STEP = .15, FOOD_RESIDUAL_MAX = 1.6;
    public static final double ROUTE_RESIDUAL_STEP = .15, ROUTE_RESIDUAL_MAX = 1.3;
    private final MarketEngine e;
    public LongEvents(MarketEngine engine){e=engine;}

    public static List<String> types(){return List.of(MINE_COLLAPSE,SETTLEMENT,TRADE_ROUTE);}
    public static String sectorOf(String type){return switch(type){case MINE_COLLAPSE->"mine";case SETTLEMENT->"build";case TRADE_ROUTE->"wild";default->"";};}
    public static long totalHours(String type){return switch(type){case MINE_COLLAPSE->96;case SETTLEMENT->120;case TRADE_ROUTE->144;default->0;};}
    /** 0 onset, 1 development, 2 recovery. */
    public static int phase(String type,long age){
        long onset=switch(type){case MINE_COLLAPSE->12;case SETTLEMENT->24;case TRADE_ROUTE->24;default->0;};
        long dev=switch(type){case MINE_COLLAPSE->36;case SETTLEMENT->72;case TRADE_ROUTE->96;default->0;};
        if(age<onset)return 0; if(age<onset+dev)return 1; return 2;
    }
    private static double lerp(double a,double b,double t){return a+(b-a)*Math.clamp(t,0,1);}
    /** External supply multiplier for the event's goods at a given age. */
    public static double supplyFactor(String type,long age){
        return switch(type){
            case MINE_COLLAPSE-> age<12?.2: age<48?.45: lerp(.45,1.0,(age-48)/48.0);
            case TRADE_ROUTE-> age<24?lerp(1.0,1.5,age/24.0): age<120?2.4: lerp(2.4,1.15,(age-120)/24.0);
            default->1.0;
        };
    }
    public static double materialConsumption(String type,long age){
        if(!type.equals(SETTLEMENT))return 1.0;
        return age<24?1.5: age<96?2.2: lerp(2.2,1.0,(age-96)/24.0);
    }
    public static double foodConsumption(String type,long age){
        if(!type.equals(SETTLEMENT))return 1.0;
        return age<24?1.05:1.15;
    }

    public boolean enabled(){return e.config.longEventsEnabled;}
    public List<MarketState.LongEvent> active(){return e.state.longEvents;}
    public boolean settlementActive(){return enabled()&&e.state.longEvents.stream().anyMatch(v->v.type.equals(SETTLEMENT));}
    /** Sectors whose short-term price headline is suppressed while a long event owns the news. */
    public boolean affectsSector(String sector){
        if(!enabled())return false;
        for(var v:e.state.longEvents){if(v.sector.equals(sector))return true;if(v.type.equals(SETTLEMENT)&&sector.equals("farm"))return true;}
        return false;
    }
    /** Supply flow multiplier for a good: active event (at most one affects a good) bounded by the persisted route residual. */
    public double supplyFactor(String item){
        if(!enabled())return 1.0;
        double f=1.0;String sector=e.good(item).sector();
        for(var v:e.state.longEvents){
            long age=e.state.hour-v.start;
            // At most one event affects a good; its factor replaces the baseline (a collapse lowers it).
            if(v.type.equals(MINE_COLLAPSE)&&sector.equals("mine"))f=supplyFactor(v.type,age);
            if(v.type.equals(TRADE_ROUTE)&&ROUTE_GOODS.contains(item))f=supplyFactor(v.type,age);
        }
        if(ROUTE_GOODS.contains(item))f=Math.max(f,e.state.routeResidual);
        return f;
    }
    /** Consumption flow multiplier: settlement materials/food bounded by the persisted food residual. */
    public double consumptionFactor(String item){
        if(!enabled())return 1.0;
        double f=1.0;
        for(var v:e.state.longEvents){
            if(!v.type.equals(SETTLEMENT))continue;
            long age=e.state.hour-v.start;
            if(BUILD_MATERIALS.contains(item))f=materialConsumption(v.type,age);
            if(FOOD.contains(item))f=foodConsumption(v.type,age);
        }
        if(FOOD.contains(item))f=Math.max(f,e.state.foodResidual);
        return f;
    }

    /** Once per market hour, before warehouses advance. Completes finished events (applying a
     * residual exactly once — removed events are persisted, so a reload never re-applies) and
     * runs the daily spawn check. Consumes RNG only while enabled. */
    public void advance(){
        if(!enabled())return;
        var it=e.state.longEvents.iterator();
        while(it.hasNext()){
            var v=it.next();
            if(e.state.hour-v.start>=totalHours(v.type)){
                if(v.type.equals(SETTLEMENT))e.state.foodResidual=Math.min(FOOD_RESIDUAL_MAX,e.state.foodResidual+FOOD_RESIDUAL_STEP);
                if(v.type.equals(TRADE_ROUTE))e.state.routeResidual=Math.min(ROUTE_RESIDUAL_MAX,e.state.routeResidual+ROUTE_RESIDUAL_STEP);
                e.pushNews(completionText(v.type));
                it.remove();
            }
        }
        if(e.state.hour>=GRACE_HOURS&&e.state.hour%24==0&&e.state.longEvents.size()<MAX_ACTIVE&&e.random()<SPAWN_CHANCE){
            List<String> avail=new ArrayList<>();
            for(String t:types()){
                String s=sectorOf(t);
                if(e.state.longEvents.stream().noneMatch(v->v.type.equals(t)||v.sector.equals(s)))avail.add(t);
            }
            if(!avail.isEmpty()){
                String t=avail.get((int)(e.random()*avail.size()));
                var v=new MarketState.LongEvent();v.type=t;v.sector=sectorOf(t);v.start=e.state.hour;
                e.state.longEvents.add(v);
                e.pushNews(spawnText(t));
            }
        }
    }

    private static String spawnText(String t) {
        return switch (t) {
            case MINE_COLLAPSE -> "Рынок: обвал на шахте — поставки руды и камня резко сократились, склады пустеют.";
            case SETTLEMENT -> "Рынок: строительство поселения — стройматериалы в дефиците, контракты смещаются к ним.";
            case TRADE_ROUTE -> "Рынок: готовится новый торговый путь — скоро товары экспедиций подешевеют.";
            default -> "Рынок: новости.";
        };
    }
    private static String completionText(String t) {
        return switch (t) {
            case MINE_COLLAPSE -> "Рынок: шахта восстановлена — поставки руды нарастают не сразу.";
            case SETTLEMENT -> "Рынок: поселение достроено — стройки затихают, спрос на еду остаётся повышенным.";
            case TRADE_ROUTE -> "Рынок: торговый путь налажен — поставки товаров экспедиций стабильны.";
            default -> "Рынок: событие завершено.";
        };
    }
    /** Plain-language cause for the market header; never promises an exact future price. */
    public String news(){
        if(!enabled()||e.state.longEvents.isEmpty())return "";
        var sb=new StringBuilder();
        for(var v:e.state.longEvents){
            if(sb.length()>0)sb.append(' ');
            int ph=phase(v.type,e.state.hour-v.start);
            sb.append(switch(v.type){
                case MINE_COLLAPSE-> ph==0?"Обвал на шахте: поставки руды и камня резко сократились, склады пустеют."
                    : ph==1?"Шахта: завалы разбирают, поставки постепенно восстанавливаются."
                    :"Шахта восстановлена, поставки нарастают не сразу.";
                case SETTLEMENT-> ph==0?"Строительство поселения: подготовка, расход стройматериалов растёт."
                    : ph==1?"Идёт строительство поселения: стройматериалы в дефиците, контракты закрывают потребности."
                    :"Поселение достроено: стройки затихают, потребление еды остаётся повышенным.";
                case TRADE_ROUTE-> ph==0?"Готовится новый торговый путь: поставки скоро вырастут."
                    : ph==1?"Новый торговый путь открыт: доступность товаров экспедиций растёт."
                    :"Торговый путь налажен, поставки стабилизируются на повышенном уровне.";
                default->"";
            });
        }
        return sb.toString();
    }

    /** Additive migration from schema 3: no active events, neutral residuals; assets never reset. */
    public void migrate(){fillMissing();}
    public void fillMissing(){if(e.state.longEvents==null)e.state.longEvents=new ArrayList<>();}
    public void validate(){
        if(e.state.longEvents==null||e.state.longEvents.size()>MAX_ACTIVE)throw new IllegalArgumentException("Повреждённые долгосрочные события");
        if(!Double.isFinite(e.state.foodResidual)||e.state.foodResidual<1||e.state.foodResidual>FOOD_RESIDUAL_MAX+1e-9)throw new IllegalArgumentException("Повреждённый остаточный спрос на еду");
        if(!Double.isFinite(e.state.routeResidual)||e.state.routeResidual<1||e.state.routeResidual>ROUTE_RESIDUAL_MAX+1e-9)throw new IllegalArgumentException("Повреждённый остаточный торговый путь");
        Set<String> seenType=new HashSet<>(),seenSector=new HashSet<>();
        for(var v:e.state.longEvents){
            if(v==null||!types().contains(v.type)||!sectorOf(v.type).equals(v.sector)||!seenType.add(v.type)||!seenSector.add(v.sector))throw new IllegalArgumentException("Повреждённое долгосрочное событие");
            if(v.start<0||v.start>e.state.hour||e.state.hour-v.start>=totalHours(v.type))throw new IllegalArgumentException("Некорректный срок события");
        }
    }
}
