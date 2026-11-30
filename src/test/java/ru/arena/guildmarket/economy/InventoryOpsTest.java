package ru.arena.guildmarket.economy;

import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class InventoryOpsTest {
    static class Stack {
        String item,components;int count,max;
        Stack(String item,String components,int count,int max){this.item=item;this.components=components;this.count=count;this.max=max;}
        Stack copy(int n){return new Stack(item,components,n,max);}
    }
    static final InventoryOps.Stacks<Stack> OPS=new InventoryOps.Stacks<>(){
        public boolean empty(Stack s){return s.count==0;}
        public boolean same(Stack a,Stack b){return a.item.equals(b.item)&&a.components.equals(b.components);}
        public int count(Stack s){return s.count;}
        public int max(Stack s){return s.max;}
        public void add(Stack s,int n){s.count+=n;}
        public void subtract(Stack s,int n){s.count-=n;}
        public Stack copy(Stack s,int n){return s.copy(n);}
    };
    private Stack wheat(int n){return new Stack("wheat","default",n,64);}
    @Test void changedComponentsAreNotCountedOrRemoved(){
        var changed=new Stack("wheat","renamed",40,64);var normal=wheat(9);var inv=new ArrayList<>(List.of(changed,normal));
        assertEquals(9,InventoryOps.count(inv,wheat(1),OPS));InventoryOps.take(inv,wheat(1),8,OPS);
        assertEquals(40,changed.count);assertEquals(1,normal.count);
    }
    @Test void removalSpansSeveralSlotsButNotOtherItems(){
        var a=wheat(2);var other=new Stack("coal","default",64,64);var b=wheat(7);var inv=new ArrayList<>(List.of(a,other,b));
        InventoryOps.take(inv,wheat(1),8,OPS);assertEquals(0,a.count);assertEquals(1,b.count);assertEquals(64,other.count);
    }
    @Test void insufficientStockDoesNotPartiallyRemove(){
        var a=wheat(2);var b=wheat(3);var inv=new ArrayList<>(List.of(a,b));
        assertThrows(IllegalArgumentException.class,()->InventoryOps.take(inv,wheat(1),6,OPS));assertEquals(2,a.count);assertEquals(3,b.count);
    }
    @Test void emptyAndOversizedRemovalRejected(){
        var inv=new ArrayList<>(List.of(wheat(64),wheat(64)));
        for(int n:new int[]{-1,0,65,Integer.MAX_VALUE})assertThrows(IllegalArgumentException.class,()->InventoryOps.take(inv,wheat(1),n,OPS));
        assertEquals(128,InventoryOps.count(inv,wheat(1),OPS));
    }
    @Test void mailMergesBeforeUsingEmptySlot(){
        var inv=new ArrayList<>(List.of(wheat(60),wheat(0)));var mail=wheat(10);
        assertEquals(10,InventoryOps.insert(inv,mail,OPS));assertEquals(64,inv.get(0).count);assertEquals(6,inv.get(1).count);assertEquals(0,mail.count);
    }
    @Test void fullInventoryRetainsIncomingMailExactly(){
        var inv=new ArrayList<>(List.of(wheat(64)));var mail=wheat(12);
        assertEquals(0,InventoryOps.insert(inv,mail,OPS));assertEquals(12,mail.count);assertEquals(64,inv.getFirst().count);
    }
    @Test void partialMailAcknowledgesOnlyActuallyInserted(){
        var inv=new ArrayList<>(List.of(wheat(62)));var mail=wheat(12);
        assertEquals(2,InventoryOps.insert(inv,mail,OPS));assertEquals(10,mail.count);assertEquals(64,inv.getFirst().count);
    }
    @Test void nonStackablesAndSixteenStacksRespectItemLimit(){
        var inv=new ArrayList<>(List.of(wheat(0),wheat(0)));var sixteen=new Stack("pearl","default",20,16);
        assertEquals(20,InventoryOps.insert(inv,sixteen,OPS));assertEquals(16,inv.get(0).count);assertEquals(4,inv.get(1).count);
        var tools=new ArrayList<>(List.of(wheat(0),wheat(0)));var tool=new Stack("tool","default",2,1);
        assertEquals(2,InventoryOps.insert(tools,tool,OPS));assertEquals(1,tools.get(0).count);assertEquals(1,tools.get(1).count);
    }
    @Test void mailDoesNotMergeIntoRenamedItems(){
        var named=new Stack("wheat","renamed",60,64);var inv=new ArrayList<>(List.of(named,wheat(0)));var mail=wheat(10);
        assertEquals(10,InventoryOps.insert(inv,mail,OPS));assertEquals(60,named.count);assertEquals("default",inv.get(1).components);
    }
    @Test void incomingAndSlotNeverAlias(){
        var inv=new ArrayList<>(List.of(wheat(0)));var mail=wheat(10);InventoryOps.insert(inv,mail,OPS);
        assertNotSame(mail,inv.getFirst());assertEquals(10,inv.getFirst().count);assertEquals(0,mail.count);
    }
    @Test void censusMatchesPerItemCountAndSkipsChangedComponents(){
        var inv=new ArrayList<>(List.of(wheat(9),new Stack("wheat","renamed",40,64),new Stack("coal","default",64,64),
            wheat(7),new Stack("coal","default",5,64),new Stack("wheat","default",0,64),new Stack("iron","named",3,64)));
        var census=InventoryOps.census(inv,s->s.item,id->new Stack(id,"default",1,64),OPS);
        for(String id:List.of("wheat","coal","iron")){
            assertEquals(InventoryOps.count(inv,new Stack(id,"default",1,64),OPS),census.getOrDefault(id,0));
        }
        assertEquals(16,census.get("wheat"));assertEquals(69,census.get("coal"));assertEquals(0,census.getOrDefault("iron",0));
        assertTrue(InventoryOps.census(new ArrayList<Stack>(),s->s.item,id->new Stack(id,"default",1,64),OPS).isEmpty());
    }
}
