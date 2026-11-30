package ru.arena.guildmarket.economy;

import org.junit.jupiter.api.Test;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

class UiRequestsTest {
    @Test void backgroundReadsNeverDisableTrades(){var s=new UiRequests();for(int i=0;i<100;i++){var id=UUID.randomUUID();s.beginRead(id,i,false);assertFalse(s.busy());s.accept(id);assertFalse(s.busy());}}
    @Test void responseToOldReadDoesNotUnlockPendingTrade(){var s=new UiRequests();var read=UUID.randomUUID();var write=UUID.randomUUID();s.beginRead(read,0,false);s.beginWrite(write,1);s.accept(read);assertTrue(s.busy());s.accept(write);assertFalse(s.busy());}
    @Test void unrelatedReplyCannotUnlockTrade(){var s=new UiRequests();s.beginWrite(UUID.randomUUID(),0);s.accept(UUID.randomUUID());assertTrue(s.busy());}
    @Test void reconciliationReadUnlocksOnlyOnItsOwnReply(){var s=new UiRequests();s.beginWrite(UUID.randomUUID(),0);assertTrue(s.writeTimedOut(200));var reconcile=UUID.randomUUID();s.beginRead(reconcile,200,true);assertTrue(s.busy());assertFalse(s.writeTimedOut(201));s.accept(reconcile);assertFalse(s.busy());}
    @Test void lateMutationReplyAlsoReleasesReconciliation(){var s=new UiRequests();var write=UUID.randomUUID();s.beginWrite(write,0);s.beginRead(UUID.randomUUID(),200,true);s.accept(write);assertFalse(s.busy());}
    @Test void duplicateMutationCannotBeStarted(){var s=new UiRequests();s.beginWrite(UUID.randomUUID(),0);assertThrows(IllegalStateException.class,()->s.beginWrite(UUID.randomUUID(),1));}
    @Test void missingReadCanBeRetriedWithoutMutationLock(){var s=new UiRequests();s.beginRead(UUID.randomUUID(),1,false);assertFalse(s.readDue(100));assertTrue(s.readDue(101));assertFalse(s.busy());}
}
