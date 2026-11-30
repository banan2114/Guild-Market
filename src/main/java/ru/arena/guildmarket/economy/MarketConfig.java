package ru.arena.guildmarket.economy;

import java.util.*;

/** Prices and budgets are integer hundredths of a credit. */
public final class MarketConfig {
    public int schema = 1;
    public int catalogEdition = 3;
    public boolean contractsEnabled = true;
    /** Guild warehouses affect buyback, NPC demand and fundamental prices. The stock ledger
     * itself always runs; disabling restores 0.2.1 market behaviour without resetting stock. */
    public boolean warehousesEnabled = true;
    /** Long-term events (Stage 3) shift real supply/consumption flows. Disabling restores 0.3.0
     * behaviour and consumes no extra RNG; persisted events and residuals are kept but inert. */
    /** Stage 4: price elasticity, substitution groups and derived fuel demand.
     * Every mechanism is a bounded pure function of quotes; disabling restores 0.4.0 behaviour. */
    /** Stage 6: guild bank — loans funded from (and repaid into) guild sector funds. */
    public boolean bankEnabled = true;
    public long bankMinLoan = 250_000;
    public long bankMaxLoan = 1_000_000;
    public boolean elasticityEnabled = true;
    public boolean longEventsEnabled = true;
    public double contractRewardMin = 2.0;
    public double contractRewardMax = 2.5;
    public long contractBudget = 250_000;
    public int contractLifetimeHours = 40;
    public int ticksPerHour = 1200;
    public boolean npcListings = true;
    public boolean npcBuyers = true;
    public boolean saleNotifications = true;
    public boolean returnNotifications = true;
    public double volatility = 0.035;
    public double listingFee = 0.02;
    public double salesTax = 0.05;
    public long startingBalance = 50_000;
    public long guildBudget = 1_500_000;
    public long buyerBudget = 750_000;
    public int maxOrders = 16;
    public int orderLifetimeHours = 72;
    public List<Good> goods = defaults();

    public record Good(String id, String name, String sector, long basePrice, int liquidity) {}

    public void validate() {
        if (!Double.isFinite(contractRewardMin)||!Double.isFinite(contractRewardMax)||contractRewardMin<1||contractRewardMax<contractRewardMin||contractRewardMax>5||schema != 1 || catalogEdition<1 || catalogEdition>3 || contractBudget<100 || contractBudget>100_000_000 || contractLifetimeHours<1 || contractLifetimeHours>720 || ticksPerHour < 200 || ticksPerHour > 72000
                || !Double.isFinite(volatility) || volatility < 0 || volatility > .15
                || !Double.isFinite(listingFee) || listingFee < 0 || listingFee > .25
                || !Double.isFinite(salesTax) || salesTax < 0 || salesTax > .5
                || startingBalance < 0 || startingBalance > 100_000_000
                || guildBudget < 100 || guildBudget > 100_000_000
                || buyerBudget < 100 || buyerBudget > 100_000_000
                || maxOrders < 1 || maxOrders > 64 || orderLifetimeHours < 1 || orderLifetimeHours > 720
                || bankMinLoan < 100 || bankMaxLoan < bankMinLoan || bankMaxLoan > 100_000_000)
            throw new IllegalArgumentException("Некорректные настройки рынка");
        if (goods == null || goods.isEmpty() || goods.size() > 256) throw new IllegalArgumentException("Каталог: от 1 до 256 товаров");
        Set<String> ids = new HashSet<>();
        for (Good g : goods) {
            if (g == null || g.id() == null || g.id().length() > 128 || !g.id().matches("[a-z0-9_.-]+:[a-z0-9_./-]+") || !ids.add(g.id())
                || g.name() == null || g.name().isBlank() || g.name().length() > 48 || g.sector() == null
                || !List.of("farm", "mine", "build", "wild").contains(g.sector())
                || g.basePrice() < 10 || g.basePrice() > 10_000_000 || g.liquidity() < 1 || g.liquidity() > 128)
                throw new IllegalArgumentException("Некорректный товар: " + g);
        }
    }

    public static List<Good> defaults() {
        List<Good> a = new ArrayList<>();
        add(a,"wheat","Пшеница","farm",120,24);
        add(a,"carrot","Морковь","farm",100,24);
        add(a,"potato","Картофель","farm",100,24);
        add(a,"beetroot","Свёкла","farm",130,16);
        add(a,"sugar_cane","Сахарный тростник","farm",90,24);
        add(a,"pumpkin","Тыква","farm",250,12);
        add(a,"melon_slice","Ломтик арбуза","farm",40,32);
        add(a,"bread","Хлеб","farm",300,16);
        add(a,"cooked_beef","Стейк","farm",550,12);
        add(a,"leather","Кожа","farm",400,12);
        add(a,"coal","Уголь","mine",300,24);
        add(a,"raw_iron","Рудное железо","mine",850,16);
        add(a,"iron_ingot","Железный слиток","mine",1200,16);
        add(a,"copper_ingot","Медный слиток","mine",220,24);
        add(a,"gold_ingot","Золотой слиток","mine",2800,8);
        add(a,"redstone","Редстоун","mine",180,24);
        add(a,"lapis_lazuli","Лазурит","mine",400,16);
        add(a,"diamond","Алмаз","mine",16000,3);
        add(a,"emerald","Изумруд","mine",9000,4);
        add(a,"netherite_scrap","Незеритовый лом","mine",85000,1);
        add(a,"cobblestone","Булыжник","build",30,48);
        add(a,"stone","Камень","build",65,32);
        add(a,"sand","Песок","build",75,32);
        add(a,"gravel","Гравий","build",70,32);
        add(a,"glass","Стекло","build",160,24);
        add(a,"clay_ball","Глина","build",100,24);
        add(a,"brick","Кирпич","build",230,16);
        add(a,"oak_log","Дубовое бревно","build",220,24);
        add(a,"spruce_log","Еловое бревно","build",230,24);
        add(a,"white_wool","Белая шерсть","build",300,16);
        add(a,"quartz","Кварц","wild",500,16);
        add(a,"blaze_rod","Огненный стержень","wild",2200,6);
        add(a,"ender_pearl","Эндер-жемчуг","wild",1800,6);
        add(a,"gunpowder","Порох","wild",650,12);
        add(a,"string","Нить","wild",180,24);
        add(a,"bone","Кость","wild",220,24);
        add(a,"slime_ball","Сгусток слизи","wild",900,8);
        add(a,"ghast_tear","Слеза гаста","wild",6000,3);
        add(a,"prismarine_shard","Осколок призмарина","wild",700,12);
        add(a,"amethyst_shard","Осколок аметиста","wild",500,16);
        // 0.2: eighty additional ordinary, default-component goods. Original forty retain their values.
        add(a,"wheat_seeds","Семена пшеницы","farm",30,32);
        add(a,"beetroot_seeds","Семена свёклы","farm",30,24);
        add(a,"melon_seeds","Семена арбуза","farm",35,24);
        add(a,"pumpkin_seeds","Семена тыквы","farm",45,24);
        add(a,"apple","Яблоко","farm",200,16);
        add(a,"sweet_berries","Сладкие ягоды","farm",70,24);
        add(a,"glow_berries","Светящиеся ягоды","farm",130,16);
        add(a,"cocoa_beans","Какао-бобы","farm",150,24);
        add(a,"bamboo","Бамбук","farm",35,48);
        add(a,"kelp","Ламинария","farm",40,32);
        add(a,"dried_kelp","Сушёная ламинария","farm",55,24);
        add(a,"cactus","Кактус","farm",90,24);
        add(a,"brown_mushroom","Коричневый гриб","farm",140,16);
        add(a,"red_mushroom","Красный гриб","farm",140,16);
        add(a,"egg","Яйцо","farm",130,12);
        add(a,"feather","Перо","farm",180,16);
        add(a,"rabbit_hide","Кроличья шкурка","farm",160,12);
        add(a,"cooked_porkchop","Жареная свинина","farm",520,12);
        add(a,"cooked_chicken","Жареная курица","farm",380,16);
        add(a,"cooked_cod","Жареная треска","farm",300,16);
        add(a,"raw_copper","Рудная медь","mine",160,24);
        add(a,"raw_gold","Рудное золото","mine",2200,8);
        add(a,"charcoal","Древесный уголь","mine",280,24);
        add(a,"flint","Кремень","mine",160,24);
        add(a,"coal_block","Угольный блок","mine",2700,8);
        add(a,"iron_block","Железный блок","mine",10800,4);
        add(a,"copper_block","Медный блок","mine",1980,8);
        add(a,"gold_block","Золотой блок","mine",25200,3);
        add(a,"redstone_block","Блок редстоуна","mine",1620,8);
        add(a,"lapis_block","Лазуритовый блок","mine",3600,6);
        add(a,"diamond_block","Алмазный блок","mine",144000,1);
        add(a,"emerald_block","Изумрудный блок","mine",81000,1);
        add(a,"netherite_ingot","Незеритовый слиток","mine",355000,1);
        add(a,"iron_nugget","Железный самородок","mine",130,32);
        add(a,"gold_nugget","Кусочек золота","mine",300,24);
        add(a,"nether_brick","Незерский кирпич","mine",90,24);
        add(a,"quartz_block","Кварцевый блок","mine",2000,8);
        add(a,"obsidian","Обсидиан","mine",1800,8);
        add(a,"crying_obsidian","Плачущий обсидиан","mine",2800,6);
        add(a,"ancient_debris","Древние обломки","mine",83000,1);
        add(a,"deepslate","Глубинный сланец","build",65,32);
        add(a,"cobbled_deepslate","Колотый глубинный сланец","build",35,48);
        add(a,"tuff","Туф","build",55,32);
        add(a,"granite","Гранит","build",55,32);
        add(a,"diorite","Диорит","build",55,32);
        add(a,"andesite","Андезит","build",55,32);
        add(a,"dirt","Земля","build",25,48);
        add(a,"grass_block","Дёрн","build",120,24);
        add(a,"sandstone","Песчаник","build",300,16);
        add(a,"red_sand","Красный песок","build",110,24);
        add(a,"red_sandstone","Красный песчаник","build",440,12);
        add(a,"terracotta","Терракота","build",400,16);
        add(a,"bricks","Кирпичи","build",920,12);
        add(a,"stone_bricks","Каменные кирпичи","build",75,32);
        add(a,"birch_log","Берёзовое бревно","build",220,24);
        add(a,"jungle_log","Бревно тропического дерева","build",240,24);
        add(a,"acacia_log","Акациевое бревно","build",240,24);
        add(a,"dark_oak_log","Бревно тёмного дуба","build",240,24);
        add(a,"mangrove_log","Мангровое бревно","build",260,20);
        add(a,"cherry_log","Вишнёвое бревно","build",280,20);
        add(a,"netherrack","Незерак","wild",25,48);
        add(a,"soul_sand","Песок душ","wild",180,24);
        add(a,"soul_soil","Почва душ","wild",160,24);
        add(a,"basalt","Базальт","wild",65,32);
        add(a,"blackstone","Чернит","wild",100,32);
        add(a,"end_stone","Эндерняк","wild",180,24);
        add(a,"chorus_fruit","Плод хоруса","wild",180,24);
        add(a,"popped_chorus_fruit","Приготовленный плод хоруса","wild",230,16);
        add(a,"glowstone_dust","Светокаменная пыль","wild",400,16);
        add(a,"magma_cream","Сгусток магмы","wild",850,12);
        add(a,"blaze_powder","Огненный порошок","wild",1100,12);
        add(a,"spider_eye","Паучий глаз","wild",280,16);
        add(a,"fermented_spider_eye","Маринованный паучий глаз","wild",520,12);
        add(a,"rotten_flesh","Гнилая плоть","wild",60,32);
        add(a,"honeycomb","Пчелиные соты","wild",350,16);
        add(a,"ink_sac","Чернильный мешок","wild",240,16);
        add(a,"glow_ink_sac","Светящийся чернильный мешок","wild",650,12);
        add(a,"prismarine_crystals","Кристалл призмарина","wild",900,8);
        add(a,"nautilus_shell","Раковина наутилуса","wild",8000,2);
        add(a,"turtle_scute","Черепаший щиток","wild",6500,3);
        // 0.7 (edition 3): enchanting supply chain — бумага (базовый материал), книги и станции
        // зачарования как крафтовая мебель, опыт в бутылках. Лазурит и кожа уже были в каталоге.
        // Цены согласованы со стоимостью рецептов (бумага 3 cane; книга 3 paper + 1 leather;
        // полка 3 книги + 6 досок; стол 2 алмаза + 4 обсидиана + книга; наковальня 3 блока
        // железа + 4 слитка) — NPC не продаёт вещь дешевле её ингредиентов.
        // Зачарованные книги НЕ добавляются: они всегда несут компоненты и не вписываются
        // в правило «только предметы со стандартными компонентами».
        add(a,"paper","Бумага","farm",120,24);
        add(a,"book","Книга","build",850,16);
        add(a,"bookshelf","Книжная полка","build",2900,12);
        add(a,"enchanting_table","Стол зачарования","build",40500,2);
        add(a,"anvil","Наковальня","build",37500,1);
        add(a,"grindstone","Точильный камень","build",700,8);
        add(a,"experience_bottle","Бросаемый опыт","wild",300,8);
        add(a,"name_tag","Именная бирка","wild",560,6);
        return a;
    }
    private static void add(List<Good> a, String id, String name, String sector, long price, int liquidity) {
        a.add(new Good("minecraft:" + id, name, sector, price, liquidity));
    }
}
