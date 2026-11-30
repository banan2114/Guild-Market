package ru.arena.guildmarket.economy;

import com.google.gson.Gson;
import java.util.function.*;

/** Staged market + staged inventory, single server thread. Does not claim crash atomicity. */
public final class MarketTransactions {
    private static final Gson JSON = new Gson();
    private MarketTransactions() {}
    @FunctionalInterface public interface Persistence { void save(MarketState state) throws Exception; }
    @FunctionalInterface public interface Mutation<I, R> { R run(MarketEngine staged, I inventory) throws Exception; }
    public record Outcome<R>(MarketEngine engine, R result) {}

    public static <I, R> Outcome<R> execute(MarketEngine current, long expectedRevision,
            Supplier<I> capture, UnaryOperator<I> copy, Mutation<I, R> mutation,
            Consumer<I> apply, Persistence persistence) throws Exception {
        if (expectedRevision != current.state.revision)
            throw new IllegalArgumentException("Данные рынка изменились. Проверьте обновлённую сумму и подтвердите сделку заново.");
        I original = capture.get();
        I inventory = copy.apply(original);
        MarketState state = JSON.fromJson(JSON.toJson(current.state), MarketState.class);
        MarketEngine staged = new MarketEngine(current.config, state);
        R result = mutation.run(staged, inventory);
        state.revision = Math.addExact(current.state.revision, 1);
        staged.validateState();
        try {
            apply.accept(inventory);
            persistence.save(state);
        } catch (Exception ex) {
            try { apply.accept(original); }
            catch (Exception restore) { ex.addSuppressed(restore); throw new IllegalStateException("Не удалось восстановить инвентарь; остановите игру и восстановите копию мира", ex); }
            throw ex;
        }
        return new Outcome<>(staged, result);
    }
}
