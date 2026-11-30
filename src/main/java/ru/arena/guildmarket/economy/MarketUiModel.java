package ru.arena.guildmarket.economy;

import java.util.*;

/** Pure, testable catalogue filtering and responsive layout, shared by the client. */
public final class MarketUiModel {
    private MarketUiModel() {}
    public enum Filter { ALL, FARM, MINE, BUILD, WILD, OWNED, FAVORITES }
    public enum Sort { CATALOG, NAME, PRICE, CHANGE }
    public static String normalize(String text) { return text == null ? "" : text.toLowerCase(Locale.ROOT).replace('ё', 'е').strip(); }
    public static List<MarketView.Row> filter(List<MarketView.Row> rows, String search, Filter filter, Sort sort) {
        String query = normalize(search);
        var result = new ArrayList<>(rows.stream().filter(g -> {
            boolean sector = switch (filter) {
                case ALL -> true; case FAVORITES -> g.favorite(); case OWNED -> g.held() + g.mail() + g.escrow() > 0;
                case FARM -> g.sector().equals("farm"); case MINE -> g.sector().equals("mine");
                case BUILD -> g.sector().equals("build"); case WILD -> g.sector().equals("wild");
            };
            return sector && (normalize(g.name()).contains(query) || normalize(g.id()).contains(query));
        }).toList());
        switch (sort) {
            case CATALOG -> {}
            case NAME -> result.sort(Comparator.comparing(g -> normalize(g.name())));
            case PRICE -> result.sort(Comparator.comparingLong(MarketView.Row::price).reversed().thenComparing(MarketView.Row::id));
            case CHANGE -> result.sort(Comparator.comparingDouble(MarketUiModel::change).reversed().thenComparing(MarketView.Row::id));
        }
        return List.copyOf(result);
    }
    public static double change(MarketView.Row row) {
        List<Long> h = row.history(); if (h.size() < 2 || h.getFirst() <= 0) return 0;
        return (h.getLast() / (double) h.getFirst() - 1) * 100;
    }
    public static int pages(int count, int perPage) { return Math.max(1, (count + perPage - 1) / perPage); }
    public record Layout(int x, int y, int w, int h, int left, int bodyY, int bodyH, int rightX, int rightW, int rows) {
        public static Layout of(int width, int height) {
            int w = Math.min(width - 16, 600), h = Math.min(height - 16, 340);
            int x = (width - w) / 2, y = (height - h) / 2;
            int left = Math.min(200, Math.max(110, w * 34 / 100));
            int bodyH = h - 100;
            return new Layout(x, y, w, h, left, y + 54, bodyH, x + left + 15, w - left - 26, Math.max(1, (bodyH - 50) / 26));
        }
    }
}
