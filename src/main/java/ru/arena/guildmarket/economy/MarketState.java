package ru.arena.guildmarket.economy;

import java.util.*;

public final class MarketState {
    public int schema = 6;
    /** Active long-term events (Stage 3); see LongEvents. Persisted so deadlines survive reloads. */
    public List<LongEvent> longEvents = new ArrayList<>();
    /** Permanent extra food consumption left by completed settlements (1.0 = none). */
    public double foodResidual = 1.0;
    /** Permanent extra wild-goods supply left by completed trade routes (1.0 = none). */
    public double routeResidual = 1.0;
    /** Bank loans (Stage 6): principals are re-allocated from guild sector funds, never printed. */
    public List<Loan> loans = new ArrayList<>();
    /** Guild warehouse stock per good, fractional units; see Warehouses for the model. */
    public Map<String, Double> warehouseStock = new LinkedHashMap<>();
    /** Capacity reserved for accepted contracts (remaining delivery count). */
    public Map<String, Integer> warehouseReserved = new LinkedHashMap<>();
    public long contractDay = -1;
    public long contractRandomState = 7153291L;
    public Map<String,Long> contractFunds = new LinkedHashMap<>();
    public List<Contract> contracts = new ArrayList<>();
    public long hour;
    public long revision;
    public int tickRemainder;
    public long randomState = 853719L;
    public long nextId = 1;
    public Map<String, Quote> quotes = new LinkedHashMap<>();
    public Map<String, Account> accounts = new LinkedHashMap<>();
    public List<Order> orders = new ArrayList<>();
    public List<Offer> offers = new ArrayList<>();
    public Map<String, Long> guildFunds = new LinkedHashMap<>();
    public long buyerFunds;
    public String eventSector = "";
    public String headline = "Торговые пути открыты. Рынок ищет равновесие.";
    public double eventFactor = 1;
    public long eventUntil;

    public static final class Loan {
        public long id;
        public String owner = "";
        public long principal;
        /** Flat interest set at issuance; never compounds. */
        public long interest;
        /** Issuance fee collected at issuance. */
        public long fee;
        public long takenAt;
        /** Hour the loan is due; after a missed payment this is extended once by 24h grace. */
        public long due;
        /** Sector whose guild funds provided (and later receive) the money. */
        public String sector = "";
        /** open → overdue (grace 24h, +5% penalty applied once) → defaulted (mailbox seized, rest forgiven) | repaid */
        public String status = "open";
    }
    public static final class LongEvent {
        public String type = "";
        public String sector = "";
        public long start;
    }
    public static final class Contract {
        public long id;
        public String item;
        public String sector;
        public String owner = "";
        public int count;
        public int delivered;
        public long unitPrice;
        public long expires;
        public long acceptedDay = -1;
        /** Bulk contract (крупный заказ): bigger batch, requires «Свой» reputation to accept. */
        public boolean bulk;
    }
    public static final class Quote {
        public long price;
        public double momentum;
        public double pressure;
        public int soldThisHour;
        public List<Long> history = new ArrayList<>();
    }
    public static final class Account {
        public long cash;
        public Map<String, Integer> mailbox = new LinkedHashMap<>();
        public List<String> journal = new ArrayList<>();
        public List<String> favorites = new ArrayList<>();
        /** Reputation with the guilds, sector → points (farm/mine/build/wild). Additive in schema 6. */
        public Map<String, Integer> reputation = new LinkedHashMap<>();
    }
    public static final class Order {
        public long id;
        public String owner;
        public String item;
        public int count;
        public long unitPrice;
        public long expires;
    }
    public static final class Offer {
        public long id;
        public String seller;
        public String item;
        public int count;
        public long unitPrice;
        public long expires;
    }
}
