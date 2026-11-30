package ru.arena.guildmarket.economy;

import java.util.*;

public final class MarketState {
    public int schema = 8;
    /** Active long-term events (Stage 3); see LongEvents. Persisted so deadlines survive reloads. */
    public List<LongEvent> longEvents = new ArrayList<>();
    /** Permanent extra food consumption left by completed settlements (1.0 = none). */
    public double foodResidual = 1.0;
    /** Permanent extra wild-goods supply left by completed trade routes (1.0 = none). */
    public double routeResidual = 1.0;
    /** Bank loans (Stage 6): principals are re-allocated from guild sector funds, never printed. */
    public List<Loan> loans = new ArrayList<>();
    /** Guild-level lifetime money flows (Stage 8, schema 7): what the guilds paid and received. Never printed. */
    public GuildStats guildStats = new GuildStats();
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
        /** One-off penalty accrued at the overdue step; doubles as the interest-penalty split for analytics. Additive in schema 7. */
        public long penalty;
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
        /** Lifetime personal money flows (Stage 8, schema 7). */
        public AccountStats stats = new AccountStats();
        /** «Дело жизни» bitmask of completed chapters; bit i == chapter i (0..7). Additive in schema 8. */
        public long deedsMask;
    }
    public static final class Order {
        public long id;
        public String owner;
        public String item;
        public int count;
        public long unitPrice;
        public long expires;
    }
    /** One-off per-good totals for «Аналитика»; bounded by the catalogue size. */
    public static final class GoodStat {
        public long unitsBought;
        public long unitsSold;
        public long spent;
        public long earned;
    }
    /** Lifetime personal money flows (schema 7). Named counters, never null. */
    public static final class AccountStats {
        public long spentOffers, spentOffersCount, spentOffersUnits;
        public long earnedVendor, earnedVendorCount, earnedVendorUnits;
        public long earnedLots, earnedLotsCount, earnedLotsUnits;
        public long taxesPaid, listingFeesPaid, lotsListed;
        public long earnedContracts, contractsCompleted;
        public long loansTaken, loansRepaid, loansDefaulted;
        public long bankInterestPaid, bankFeesPaid, bankPenaltiesPaid, seizedLosses;
        /** Per-good counters; keys are catalogue ids only, size ≤ 256 (see validateState). */
        public Map<String, GoodStat> goods = new LinkedHashMap<>();
    }
    /** Per-sector guild money flows (schema 7). */
    public static final class SectorFlows {
        public long paidVendor;
        public long paidContracts;
        public long bankFeesReceived;
        public long bankInterestReceived;
        public long writtenOff;
    }
    /** Guild-level lifetime money flows; `paidLots` comes from the global buyer budget, not a sector. */
    public static final class GuildStats {
        public Map<String, SectorFlows> sectors = new LinkedHashMap<>();
        public long paidLots;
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
