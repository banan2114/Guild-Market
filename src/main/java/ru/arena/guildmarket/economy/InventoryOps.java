package ru.arena.guildmarket.economy;

import java.util.List;

/** The same component-aware transfer algorithm is used in Minecraft and fake-stack tests. */
public final class InventoryOps {
    private InventoryOps() {}
    public interface Stacks<S> {
        boolean empty(S s);
        boolean same(S a, S b);
        int count(S s);
        int max(S s);
        void add(S s, int n);
        void subtract(S s, int n);
        S copy(S s, int count);
    }
    public static <S> int count(List<S> inventory, S sample, Stacks<S> stacks) {
        int n = 0;
        for (S s : inventory) if (!stacks.empty(s) && stacks.same(s, sample)) n = Math.addExact(n, stacks.count(s));
        return n;
    }
    public static <S> void take(List<S> inventory, S sample, int count, Stacks<S> stacks) {
        if (count < 1 || count > 64 || count(inventory, sample, stacks) < count)
            throw new IllegalArgumentException("Недостаточно обычных предметов в основном инвентаре. Именованные/изменённые не принимаются.");
        int left = count;
        for (S s : inventory) {
            if (stacks.empty(s) || !stacks.same(s, sample)) continue;
            int n = Math.min(left, stacks.count(s)); stacks.subtract(s, n); left -= n;
            if (left == 0) return;
        }
        throw new IllegalStateException("Несогласованный инвентарь");
    }
    public static <S> int insert(List<S> inventory, S incoming, Stacks<S> stacks) {
        int before = stacks.count(incoming);
        for (S target : inventory) {
            if (stacks.empty(target) || !stacks.same(target, incoming)) continue;
            int n = Math.min(stacks.count(incoming), Math.max(0, Math.min(64, stacks.max(target)) - stacks.count(target)));
            stacks.add(target, n); stacks.subtract(incoming, n);
            if (stacks.empty(incoming)) return before;
        }
        for (int i = 0; i < inventory.size() && !stacks.empty(incoming); i++) {
            if (!stacks.empty(inventory.get(i))) continue;
            int n = Math.min(stacks.count(incoming), Math.min(64, stacks.max(incoming)));
            if (n < 1) throw new IllegalArgumentException("Некорректный размер стека");
            inventory.set(i, stacks.copy(incoming, n)); stacks.subtract(incoming, n);
        }
        return before - stacks.count(incoming);
    }
}
