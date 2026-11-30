package runner;
import java.lang.reflect.*;
import java.nio.file.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
public final class TestRunner {
    public static void main(String[] args) throws Exception {
        int pass=0,fail=0;
        for(String cn:args){
            Class<?> c=Class.forName(cn);
            List<Method> tests=new ArrayList<>();
            for(Method m:c.getDeclaredMethods())if(m.isAnnotationPresent(Test.class))tests.add(m);
            tests.sort(Comparator.comparing(Method::getName));
            for(Method m:tests){
                Constructor<?> ctor=c.getDeclaredConstructor();ctor.setAccessible(true);Object inst=ctor.newInstance();
                List<Path> dirs=new ArrayList<>();
                for(Field f:c.getDeclaredFields()){
                    if(f.isAnnotationPresent(TempDir.class)){
                        Path d=Files.createTempDirectory("gm-test");dirs.add(d);
                        f.setAccessible(true);f.set(inst,d);
                    }
                }
                m.setAccessible(true);
                try{m.invoke(inst);pass++;System.out.println("PASS "+c.getSimpleName()+"."+m.getName());}
                catch(Throwable t){
                    Throwable cause=t instanceof InvocationTargetException&&t.getCause()!=null?t.getCause():t;
                    fail++;System.out.println("FAIL "+c.getSimpleName()+"."+m.getName()+": "+cause);
                    cause.printStackTrace(System.out);
                }
                finally{for(Path d:dirs)delete(d);}
            }
        }
        System.out.println("==== RESULT: "+pass+" passed, "+fail+" failed ====");
        System.exit(fail==0?0:1);
    }
    private static void delete(Path p){
        try{if(Files.isDirectory(p)){try(var s=Files.list(p)){for(Path q:s.toList())delete(q);}}Files.deleteIfExists(p);}catch(Exception ignored){}
    }
}
