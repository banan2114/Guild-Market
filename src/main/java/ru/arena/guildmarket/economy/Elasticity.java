package ru.arena.guildmarket.economy;

import java.util.*;

/** Stage 4: price elasticity and substitution links between goods.
 *
 * <p>Three small, explicitly calibrated mechanisms; none of them consumes RNG and none of them
 * creates demand out of nothing:
 * <ul>
 * <li>{@link #demandMultiplier(String) Price response}: how strongly NPC demand answers a move
 * away from the base price. Necessary goods (basic food) react weakly, ordinary goods moderately,
 * luxuries strongly. Clamped to [{@link #DEMAND_MIN}, {@link #DEMAND_MAX}].</li>
 * <li>{@link #substitutionWeight(String) Substitution}: within an explicit substitution group
 * (oak/spruce logs, cobblestone/stone) demand tilts toward the cheaper member as relative prices
 * diverge. The group's total demand is exactly conserved (weights are renormalized so that
 * Σ weight·liquidity = Σ liquidity), so substitution only reallocates demand inside the group —
 * it cannot amplify it, and there is no cross-group chain reaction.</li>
 * <li>{@link #consumptionMultiplier(String) Derived demand}: metal smelting visibly burns fuel.
 * Consumption of fuel goods rises when metal prices sit above their bases, capped at
 * {@link #FUEL_MAX}. Fuel does not feed back into metal demand, so the coupling is one-way and
 * bounded.</li>
 * </ul>
 *
 * <p>With {@code elasticityEnabled=false} every method returns exactly 1.0 (no RNG, no behaviour
 * change), restoring 0.4.0 semantics; nothing is stored in the save, so this needs no schema
 * bump. Deterministic: a pure function of current quotes and the catalogue.
 *
 * <p>Goods missing from the catalogue are inert, so custom catalogues do not fail validation —
 * only the goods actually listed participate.
 */
public final class Elasticity {
    /** NPC-demand price elasticity exponents (how fast demand falls as price rises above base). */
    public static final double ELASTICITY_NECESSARY = 0.18;
    public static final double ELASTICITY_REGULAR = 0.45;
    public static final double ELASTICITY_OPTIONAL = 0.95;
    /** Bounds for the total demand multiplier (price response × substitution weight). */
    public static final double DEMAND_MIN = 0.55;
    public static final double DEMAND_MAX = 1.45;
    /** Substitution tilt: weight_i = clamp((geoMeanPrice / price_i)^SUBST_EXPONENT, MIN, MAX). */
    public static final double SUBST_EXPONENT = 0.9;
    public static final double SUBST_MIN = 0.60;
    public static final double SUBST_MAX = 1.60;
    /** Derived fuel demand: consumption factor = 1 + COUPLING × max(0, metalPriceLevel − 1), capped. */
    public static final double FUEL_COUPLING = 0.30;
    public static final double FUEL_MAX = 1.35;
    private static final double EPS = 1e-9;

    private static final Set<String> NECESSARY = Set.of(
            "minecraft:wheat", "minecraft:carrot", "minecraft:potato", "minecraft:beetroot",
            "minecraft:bread", "minecraft:egg", "minecraft:apple",
            "minecraft:cooked_beef", "minecraft:cooked_porkchop", "minecraft:cooked_chicken", "minecraft:cooked_cod");
    private static final Set<String> OPTIONAL = Set.of(
            "minecraft:diamond", "minecraft:emerald", "minecraft:gold_ingot",
            "minecraft:blaze_rod", "minecraft:ender_pearl", "minecraft:ghast_tear", "minecraft:slime_ball");
    /** Explicit substitution groups; two members each, no overlap, deliberately few. */
    private static final List<List<String>> SUBSTITUTION_GROUPS = List.of(
            List.of("minecraft:oak_log", "minecraft:spruce_log"),
            List.of("minecraft:cobblestone", "minecraft:stone"));
    private static final Set<String> FUELS = Set.of("minecraft:coal", "minecraft:charcoal");
    private static final Set<String> METALS = Set.of(
            "minecraft:raw_iron", "minecraft:iron_ingot", "minecraft:copper_ingot", "minecraft:gold_ingot");

    private final MarketEngine e;
    public Elasticity(MarketEngine engine) { e = engine; }

    /** Elasticity class of a good; drives the price-response exponent. */
    public double elasticity(String item) {
        if (NECESSARY.contains(item)) return ELASTICITY_NECESSARY;
        if (OPTIONAL.contains(item)) return ELASTICITY_OPTIONAL;
        return ELASTICITY_REGULAR;
    }

    private double priceRatio(String item) {
        var g = e.good(item);
        long price = Math.max(1, e.state.quotes.get(item).price);
        return g.basePrice() / (double) price;
    }

    /** Price response alone, exactly 1.0 at the base price; clamped to [DEMAND_MIN, DEMAND_MAX] before substitution. */
    public double priceResponse(String item) {
        if (!e.config.elasticityEnabled) return 1.0;
        return Math.clamp(Math.pow(priceRatio(item), elasticity(item)), DEMAND_MIN, DEMAND_MAX);
    }

    /** Group-conserved substitution weight; exactly 1.0 for goods outside groups or when peers move together. */
    public double substitutionWeight(String item) {
        if (!e.config.elasticityEnabled) return 1.0;
        for (var group : SUBSTITUTION_GROUPS) {
            if (!group.contains(item)) continue;
            List<MarketConfig.Good> members = present(group);
            if (members.size() < 2) return 1.0;
            double logMean = 0;
            for (var m : members) logMean += Math.log(ratio(m));
            double mean = Math.exp(logMean / members.size());
            double sumWeighted = 0, sumLiquidity = 0;
            double[] weight = new double[members.size()];
            for (int i = 0; i < members.size(); i++) {
                weight[i] = Math.clamp(Math.pow(mean / ratio(members.get(i)), SUBST_EXPONENT), SUBST_MIN, SUBST_MAX);
                sumWeighted += weight[i] * members.get(i).liquidity();
                sumLiquidity += members.get(i).liquidity();
            }
            if (sumWeighted < EPS) return 1.0;
            double scale = sumLiquidity / sumWeighted;
            for (int i = 0; i < members.size(); i++) if (members.get(i).id().equals(item)) return weight[i] * scale;
            return 1.0;
        }
        return 1.0;
    }

    /** Total NPC-demand multiplier: price response × substitution weight. Exactly 1.0 when disabled. */
    public double demandMultiplier(String item) {
        if (!e.config.elasticityEnabled) return 1.0;
        e.good(item);
        return Math.clamp(priceResponse(item) * substitutionWeight(item), DEMAND_MIN, DEMAND_MAX);
    }

    /** Metal price level: geometric-mean price/base over the catalogue's metal goods; 1.0 at base. */
    public double metalPriceLevel() {
        double logSum = 0; int n = 0;
        for (var g : e.config.goods) {
            if (!METALS.contains(g.id())) continue;
            logSum += Math.log(Math.max(1, e.state.quotes.get(g.id()).price) / (double) g.basePrice());
            n++;
        }
        return n == 0 ? 1.0 : Math.exp(logSum / n);
    }

    /** Price/base ratio of a catalogue good; exactly 1.0 at the base price. */
    private double ratio(MarketConfig.Good m) {
        return Math.max(1, e.state.quotes.get(m.id()).price) / (double) m.basePrice();
    }

    /** Derived fuel demand factor, one-way and capped: 1.0 at/under base metal prices, ≤ FUEL_MAX. */
    public double fuelMultiplier() {
        if (!e.config.elasticityEnabled) return 1.0;
        double level = metalPriceLevel();
        return Math.min(FUEL_MAX, 1.0 + FUEL_COUPLING * Math.max(0.0, level - 1.0));
    }

    /** Consumption multiplier for warehouse background burn; 1.0 for everything except fuel goods. */
    public double consumptionMultiplier(String item) {
        if (!e.config.elasticityEnabled) return 1.0;
        return FUELS.contains(item) ? fuelMultiplier() : 1.0;
    }

    private List<MarketConfig.Good> present(List<String> ids) {
        List<MarketConfig.Good> out = new ArrayList<>(ids.size());
        for (var g : e.config.goods) if (ids.contains(g.id())) out.add(g);
        return out;
    }
}
