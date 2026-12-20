package local.wbmc;
import java.nio.file.*;
import java.util.*;
public class CheckForms {
    public static void main(String[] args)throws Exception{
        Set<String> ids=new TreeSet<>();
        Set<Bestiary.Rig> rigs=new HashSet<>();
        for(String line:Files.readAllLines(Path.of(args[0]))){
            String id=line.replace("\ufeff","").trim().split("\\s+")[0];
            if(id.isEmpty())continue;
            var m=Bestiary.resolve(id);
            if(m==null||!id.equals(m.id())||m.width()<=0||m.height()<=0||!ids.add(id))throw new AssertionError(id);
            if((id.startsWith("boat_transport_")||id.startsWith("boat_trading_"))&&m.figure()==null)throw new AssertionError(id);
            rigs.add(m.rig());
            System.out.println(id+"\t"+m.name()+"\t"+m.rig()+"\t"+m.width()+"\t"+m.height());
        }
        if(rigs.size()!=Bestiary.Rig.values().length)throw new AssertionError(rigs);
        System.err.println(ids.size()+" IDs / "+rigs.size()+" rigs");
    }
}
