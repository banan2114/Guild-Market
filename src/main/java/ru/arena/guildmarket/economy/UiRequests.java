package ru.arena.guildmarket.economy;

import java.util.UUID;

/** Read-only polling never locks trades. Only an unacknowledged mutation/reconciliation does. */
public final class UiRequests {
    private UUID write, read, reconcile;
    private long writeAt, readAt;
    public boolean busy() { return write != null; }
    public boolean reading() { return read != null; }
    public void beginWrite(UUID token,long tick) {
        if (busy()) throw new IllegalStateException("Уже ожидается ответ на сделку");
        write=token;writeAt=tick;
    }
    public void beginRead(UUID token,long tick,boolean reconciliation) {
        read=token;readAt=tick;
        if (reconciliation && busy()) { reconcile=token;writeAt=tick; }
    }
    public void accept(UUID token) {
        if (token.equals(write) || token.equals(reconcile)) { write=null;reconcile=null; }
        if (token.equals(read)) read=null;
    }
    public boolean writeTimedOut(long tick) { return busy() && tick-writeAt>=200; }
    public boolean readDue(long tick) { return read==null || tick-readAt>=100; }
}
