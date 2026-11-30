package org.junit.jupiter.api;
import java.util.Objects;
import java.util.function.Supplier;
/** Minimal JUnit-Jupiter-compatible assertions for the offline harness (used subset only). */
public final class Assertions {
    private Assertions(){}
    private static String msg(String m){return m==null?"":m+": ";}
    private static String msg(Supplier<String> m){return m==null?"":msg(m.get());}
    public static void fail(){throw new AssertionError("fail");}
    public static void fail(String m){throw new AssertionError(m);}
    public static void fail(Throwable t){throw new AssertionError(t);}
    public static void fail(String m,Throwable t){throw new AssertionError(m,t);}
    public static void assertTrue(boolean c){if(!c)throw new AssertionError("expected true");}
    public static void assertTrue(boolean c,String m){if(!c)throw new AssertionError(msg(m)+"expected true");}
    public static void assertTrue(boolean c,Supplier<String> m){if(!c)throw new AssertionError(msg(m)+"expected true");}
    public static void assertFalse(boolean c){if(c)throw new AssertionError("expected false");}
    public static void assertFalse(boolean c,String m){if(c)throw new AssertionError(msg(m)+"expected false");}
    public static void assertFalse(boolean c,Supplier<String> m){if(c)throw new AssertionError(msg(m)+"expected false");}
    public static void assertNull(Object o){if(o!=null)throw new AssertionError("expected null but was "+o);}
    public static void assertNull(Object o,String m){if(o!=null)throw new AssertionError(msg(m)+"expected null but was "+o);}
    public static void assertNotNull(Object o){if(o==null)throw new AssertionError("expected not null");}
    public static void assertNotNull(Object o,String m){if(o==null)throw new AssertionError(msg(m)+"expected not null");}
    public static void assertNotSame(Object a,Object b){if(a==b)throw new AssertionError("expected not same");}
    public static void assertNotSame(Object a,Object b,String m){if(a==b)throw new AssertionError(msg(m)+"expected not same");}
    public static void assertSame(Object a,Object b){if(a!=b)throw new AssertionError("expected same");}
    public static void assertSame(Object a,Object b,String m){if(a!=b)throw new AssertionError(msg(m)+"expected same");}
    public static void assertEquals(long e,long a){if(e!=a)throw new AssertionError("expected "+e+" but was "+a);}
    public static void assertEquals(long e,long a,String m){if(e!=a)throw new AssertionError(msg(m)+"expected "+e+" but was "+a);}
    public static void assertEquals(long e,long a,Supplier<String> m){if(e!=a)throw new AssertionError(msg(m)+"expected "+e+" but was "+a);}
    public static void assertEquals(int e,int a){if(e!=a)throw new AssertionError("expected "+e+" but was "+a);}
    public static void assertEquals(int e,int a,String m){if(e!=a)throw new AssertionError(msg(m)+"expected "+e+" but was "+a);}
    public static void assertEquals(short e,short a){if(e!=a)throw new AssertionError("expected "+e+" but was "+a);}
    public static void assertEquals(byte e,byte a){if(e!=a)throw new AssertionError("expected "+e+" but was "+a);}
    public static void assertEquals(char e,char a){if(e!=a)throw new AssertionError("expected "+e+" but was "+a);}
    public static void assertEquals(double e,double a){if(Double.doubleToLongBits(e)!=Double.doubleToLongBits(a))throw new AssertionError("expected "+e+" but was "+a);}
    public static void assertEquals(double e,double a,String m){if(Double.doubleToLongBits(e)!=Double.doubleToLongBits(a))throw new AssertionError(msg(m)+"expected "+e+" but was "+a);}
    public static void assertEquals(double e,double a,double d){if(!(Math.abs(e-a)<=d)&&Double.doubleToLongBits(e)!=Double.doubleToLongBits(a))throw new AssertionError("expected "+e+" but was "+a+" (delta "+d+")");}
    public static void assertEquals(double e,double a,double d,String m){if(!(Math.abs(e-a)<=d)&&Double.doubleToLongBits(e)!=Double.doubleToLongBits(a))throw new AssertionError(msg(m)+"expected "+e+" but was "+a+" (delta "+d+")");}
    public static void assertEquals(float e,float a){if(Float.floatToIntBits(e)!=Float.floatToIntBits(a))throw new AssertionError("expected "+e+" but was "+a);}
    public static void assertEquals(float e,float a,float d){if(!(Math.abs(e-a)<=d)&&Float.floatToIntBits(e)!=Float.floatToIntBits(a))throw new AssertionError("expected "+e+" but was "+a);}
    public static void assertEquals(Object e,Object a){if(!Objects.equals(e,a))throw new AssertionError("expected "+e+" but was "+a);}
    public static void assertEquals(Object e,Object a,String m){if(!Objects.equals(e,a))throw new AssertionError(msg(m)+"expected "+e+" but was "+a);}
    public static void assertEquals(Object e,Object a,Supplier<String> m){if(!Objects.equals(e,a))throw new AssertionError(msg(m)+"expected "+e+" but was "+a);}
    @SuppressWarnings("unchecked")
    public static <T extends Throwable> T assertThrows(Class<T> type,Executable ex){
        try{ex.execute();}catch(Throwable t){if(type.isInstance(t))return (T)t;throw new AssertionError("unexpected exception type "+t.getClass().getName()+", expected "+type.getName(),t);}
        throw new AssertionError("expected "+type.getName()+" but nothing was thrown");
    }
    @SuppressWarnings("unchecked")
    public static <T extends Throwable> T assertThrows(Class<T> type,Executable ex,String m){
        try{ex.execute();}catch(Throwable t){if(type.isInstance(t))return (T)t;throw new AssertionError(msg(m)+"unexpected exception type "+t.getClass().getName(),t);}
        throw new AssertionError(msg(m)+"expected "+type.getName()+" but nothing was thrown");
    }
    public static void assertEquals(byte e,Byte a){assertEquals((Object)e,(Object)a);}
    public static void assertEquals(byte e,Byte a,String m){assertEquals((Object)e,(Object)a,m);}
    public static void assertEquals(Byte e,byte a){assertEquals((Object)e,(Object)a);}
    public static void assertEquals(Byte e,byte a,String m){assertEquals((Object)e,(Object)a,m);}
    public static void assertEquals(Byte e,Byte a){assertEquals((Object)e,(Object)a);}
    public static void assertEquals(Byte e,Byte a,String m){assertEquals((Object)e,(Object)a,m);}
    public static void assertEquals(short e,Short a){assertEquals((Object)e,(Object)a);}
    public static void assertEquals(short e,Short a,String m){assertEquals((Object)e,(Object)a,m);}
    public static void assertEquals(Short e,short a){assertEquals((Object)e,(Object)a);}
    public static void assertEquals(Short e,short a,String m){assertEquals((Object)e,(Object)a,m);}
    public static void assertEquals(Short e,Short a){assertEquals((Object)e,(Object)a);}
    public static void assertEquals(Short e,Short a,String m){assertEquals((Object)e,(Object)a,m);}
    public static void assertEquals(int e,Integer a){assertEquals((Object)e,(Object)a);}
    public static void assertEquals(int e,Integer a,String m){assertEquals((Object)e,(Object)a,m);}
    public static void assertEquals(Integer e,int a){assertEquals((Object)e,(Object)a);}
    public static void assertEquals(Integer e,int a,String m){assertEquals((Object)e,(Object)a,m);}
    public static void assertEquals(Integer e,Integer a){assertEquals((Object)e,(Object)a);}
    public static void assertEquals(Integer e,Integer a,String m){assertEquals((Object)e,(Object)a,m);}
    public static void assertEquals(long e,Long a){assertEquals((Object)e,(Object)a);}
    public static void assertEquals(long e,Long a,String m){assertEquals((Object)e,(Object)a,m);}
    public static void assertEquals(Long e,long a){assertEquals((Object)e,(Object)a);}
    public static void assertEquals(Long e,long a,String m){assertEquals((Object)e,(Object)a,m);}
    public static void assertEquals(Long e,Long a){assertEquals((Object)e,(Object)a);}
    public static void assertEquals(Long e,Long a,String m){assertEquals((Object)e,(Object)a,m);}
    public static void assertEquals(float e,Float a){assertEquals((Object)e,(Object)a);}
    public static void assertEquals(float e,Float a,String m){assertEquals((Object)e,(Object)a,m);}
    public static void assertEquals(Float e,float a){assertEquals((Object)e,(Object)a);}
    public static void assertEquals(Float e,float a,String m){assertEquals((Object)e,(Object)a,m);}
    public static void assertEquals(Float e,Float a){assertEquals((Object)e,(Object)a);}
    public static void assertEquals(Float e,Float a,String m){assertEquals((Object)e,(Object)a,m);}
    public static void assertEquals(double e,Double a){assertEquals((Object)e,(Object)a);}
    public static void assertEquals(double e,Double a,String m){assertEquals((Object)e,(Object)a,m);}
    public static void assertEquals(Double e,double a){assertEquals((Object)e,(Object)a);}
    public static void assertEquals(Double e,double a,String m){assertEquals((Object)e,(Object)a,m);}
    public static void assertEquals(Double e,Double a){assertEquals((Object)e,(Object)a);}
    public static void assertEquals(Double e,Double a,String m){assertEquals((Object)e,(Object)a,m);}
    public static void assertEquals(char e,Character a){assertEquals((Object)e,(Object)a);}
    public static void assertEquals(char e,Character a,String m){assertEquals((Object)e,(Object)a,m);}
    public static void assertEquals(Character e,char a){assertEquals((Object)e,(Object)a);}
    public static void assertEquals(Character e,char a,String m){assertEquals((Object)e,(Object)a,m);}
    public static void assertEquals(Character e,Character a){assertEquals((Object)e,(Object)a);}
    public static void assertEquals(Character e,Character a,String m){assertEquals((Object)e,(Object)a,m);}
}
