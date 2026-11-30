package ru.arena.guildmarket.economy;

import java.util.*;

public final class HistoryUi {
    private HistoryUi() {}
    public enum Kind { ALL, SALES, PURCHASES, LISTINGS, MAIL, CONTRACTS }
    public static List<String> filter(List<String> journal,String query,Kind kind) {
        String q=MarketUiModel.normalize(query);
        return journal.stream().filter(s->MarketUiModel.normalize(s).contains(q)).filter(s->switch(kind){
            case ALL->true;case SALES->s.contains("NPC купил")||s.contains("Гильдия:");case CONTRACTS->s.contains("Контракт #");
            case PURCHASES->s.contains("Куплено ");case LISTINGS->s.contains("Лот #");case MAIL->s.contains("Почта:");
        }).toList();
    }
    public static String duration(long hours,int ticksPerHour) {
        long minutes=(long)Math.ceil(Math.max(0,hours)*(ticksPerHour/1200.0));
        if(minutes<60)return minutes+" мин игры";
        return minutes/60+" ч "+(minutes%60)+" мин игры";
    }
    public static String display(String record,int ticksPerHour) {
        int end=record.indexOf(" · ");
        if(record.startsWith("Ч")&&end>1)try{return duration(Long.parseLong(record.substring(1,end)),ticksPerHour)+record.substring(end);}catch(NumberFormatException ignored){}
        return record;
    }
}
