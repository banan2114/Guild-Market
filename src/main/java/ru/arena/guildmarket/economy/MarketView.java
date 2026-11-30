package ru.arena.guildmarket.economy;

import java.util.List;

/** Bounded, read-only network projection: no other accounts or mutable engine objects. */
public record MarketView(long revision, long hour, long cash, String headline, String message,
                         boolean locked, boolean npcListings, boolean npcBuyers, double listingFee, double salesTax,
                         int ticksPerHour, int untilNextHour, long buyerFunds, int maxOrders, int lifetime,
                         List<Row> goods, List<Listing> offers, List<Listing> orders, List<String> journal,
                         List<ContractRow> contracts, boolean contractsEnabled, long contractsRefresh, int contractLifetime,
                         boolean warehousesEnabled, boolean longEventsEnabled, String eventNews,
                         boolean bankEnabled, long bankMinLoan, long bankMaxLoan, List<LoanRow> loans,
                         java.util.Map<String,Integer> reputation, int bankRebatePp, boolean bankFeeWaived) {
    public MarketView(long revision,long hour,long cash,String headline,String message,boolean locked,boolean npcListings,boolean npcBuyers,double listingFee,double salesTax,int ticksPerHour,int untilNextHour,long buyerFunds,int maxOrders,int lifetime,List<Row> goods,List<Listing> offers,List<Listing> orders,List<String> journal){
        this(revision,hour,cash,headline,message,locked,npcListings,npcBuyers,listingFee,salesTax,ticksPerHour,untilNextHour,buyerFunds,maxOrders,lifetime,goods,offers,orders,journal,List.of(),true,(hour/24+1)*24,40,true,true,"",true,250_000L,1_000_000L,List.of(),java.util.Map.of(),0,false);
    }
    public MarketView(long revision,long hour,long cash,String headline,String message,boolean locked,boolean npcListings,boolean npcBuyers,double listingFee,double salesTax,int ticksPerHour,int untilNextHour,long buyerFunds,int maxOrders,int lifetime,List<Row> goods,List<Listing> offers,List<Listing> orders,List<String> journal,List<ContractRow> contracts,boolean contractsEnabled,long contractsRefresh,int contractLifetime){
        this(revision,hour,cash,headline,message,locked,npcListings,npcBuyers,listingFee,salesTax,ticksPerHour,untilNextHour,buyerFunds,maxOrders,lifetime,goods,offers,orders,journal,contracts,contractsEnabled,contractsRefresh,contractLifetime,true,true,"",true,250_000L,1_000_000L,List.of(),java.util.Map.of(),0,false);
    }
    public MarketView(long revision,long hour,long cash,String headline,String message,boolean locked,boolean npcListings,boolean npcBuyers,double listingFee,double salesTax,int ticksPerHour,int untilNextHour,long buyerFunds,int maxOrders,int lifetime,List<Row> goods,List<Listing> offers,List<Listing> orders,List<String> journal,List<ContractRow> contracts,boolean contractsEnabled,long contractsRefresh,int contractLifetime,boolean warehousesEnabled){
        this(revision,hour,cash,headline,message,locked,npcListings,npcBuyers,listingFee,salesTax,ticksPerHour,untilNextHour,buyerFunds,maxOrders,lifetime,goods,offers,orders,journal,contracts,contractsEnabled,contractsRefresh,contractLifetime,warehousesEnabled,true,"",true,250_000L,1_000_000L,List.of(),java.util.Map.of(),0,false);
    }
    public MarketView(long revision,long hour,long cash,String headline,String message,boolean locked,boolean npcListings,boolean npcBuyers,double listingFee,double salesTax,int ticksPerHour,int untilNextHour,long buyerFunds,int maxOrders,int lifetime,List<Row> goods,List<Listing> offers,List<Listing> orders,List<String> journal,List<ContractRow> contracts,boolean contractsEnabled,long contractsRefresh,int contractLifetime,boolean warehousesEnabled,boolean longEventsEnabled,String eventNews){
        this(revision,hour,cash,headline,message,locked,npcListings,npcBuyers,listingFee,salesTax,ticksPerHour,untilNextHour,buyerFunds,maxOrders,lifetime,goods,offers,orders,journal,contracts,contractsEnabled,contractsRefresh,contractLifetime,warehousesEnabled,longEventsEnabled,eventNews,true,250_000L,1_000_000L,List.of(),java.util.Map.of(),0,false);
    }
    public record ContractRow(long id,String item,String sector,int count,int delivered,long unitPrice,long expires,boolean accepted,boolean bulk) {}
    public record LoanRow(long id,long principal,long interest,long fee,long takenAt,long due,String sector,String status) {}
    public record Row(String id, String name, String sector, long price, long maxUnitPrice, long vendorPrice,
                      int vendorCapacity, long guildFunds, int held, int mail, int escrow, List<Long> history, boolean favorite,
                      int stock, int stockTarget, int stockCapacity, int stockReserved, String stockStatus, String stockNote) {
        public Row(String id,String name,String sector,long price,long maxUnitPrice,long vendorPrice,int vendorCapacity,long guildFunds,int held,int mail,int escrow,List<Long> history) {
            this(id,name,sector,price,maxUnitPrice,vendorPrice,vendorCapacity,guildFunds,held,mail,escrow,history,false);
        }
        public Row(String id,String name,String sector,long price,long maxUnitPrice,long vendorPrice,int vendorCapacity,long guildFunds,int held,int mail,int escrow,List<Long> history,boolean favorite) {
            this(id,name,sector,price,maxUnitPrice,vendorPrice,vendorCapacity,guildFunds,held,mail,escrow,history,favorite,0,0,0,0,"","");
        }
    }
    public record Listing(long id, String item, String seller, int count, long unitPrice, long expires, String status) {
        public Listing(long id,String item,String seller,int count,long unitPrice,long expires){this(id,item,seller,count,unitPrice,expires,"");}
    }
}
