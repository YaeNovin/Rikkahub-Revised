import com.tyme.solar.SolarTime;
import com.tyme.lunar.LunarHour;
import com.tyme.eightchar.EightChar;
import com.tyme.eightchar.provider.impl.DefaultEightCharProvider;
import com.tyme.eightchar.provider.impl.LunarSect2EightCharProvider;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Executes the unmodified Kotlin/JVM artifact; no Android dependency changes. */
public class TymeProbe {
    private static String quote(String s) {
        return "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n").replace("\r", "\\r") + "\"";
    }
    private static void provider(int sect) {
        LunarHour.Companion.setProvider(sect == 1 ? new DefaultEightCharProvider() : new LunarSect2EightCharProvider());
    }
    private static String calculate(String id, int[] v, int sect) {
        provider(sect);
        try {
            SolarTime time = SolarTime.fromYmdHms(v[0], v[1], v[2], v[3], v[4], v[5]);
            LunarHour hour = time.getLunarHour();
            EightChar p = hour.getEightChar();
            String pillars = String.join(",", List.of(quote(p.getYear().toString()),quote(p.getMonth().toString()),quote(p.getDay().toString()),quote(p.getHour().toString())));
            return "{\"id\":"+quote(id)+",\"sect\":"+sect+",\"raw\":"+quote(p.toString())+",\"lunarRaw\":"+quote(hour.toString())+",\"pillars\":["+pillars+"]}";
        } catch(Exception e) {
            return "{\"id\":"+quote(id)+",\"sect\":"+sect+",\"error\":"+quote(e.getClass().getSimpleName()+": "+e.getMessage())+"}";
        } finally { provider(1); }
    }
    public static void main(String[] args) throws Exception {
        System.setOut(new java.io.PrintStream(System.out, true, StandardCharsets.UTF_8));
        List<String> rows = new ArrayList<>();
        for(String line : Files.readAllLines(Path.of(args[0]), StandardCharsets.UTF_8)) {
            if(line.isBlank()) continue;
            String[] parts = line.split(",");
            int[] v = Arrays.stream(parts).skip(1).mapToInt(Integer::parseInt).toArray();
            rows.add(calculate(parts[0],v,1));
            rows.add(calculate(parts[0],v,2));
        }
        provider(1);
        LunarHour same = SolarTime.fromYmdHms(2023,1,22,23,30,0).getLunarHour();
        String before = same.getEightChar().toString();
        provider(2);
        String after = same.getEightChar().toString();
        provider(1);
        long start = System.nanoTime();
        for(int n=0;n<500;n++) SolarTime.fromYmdHms(2000+n%25,1+n%12,1+n%28,n%24,n%60,0).getLunarHour().getEightChar();
        double ms = (System.nanoTime()-start)/1e6;
        System.out.println("{\"engine\":\"tyme4kt-jvm\",\"version\":\"1.5.2\",\"rows\":["+String.join(",",rows)+"],\"globalProvider\":{\"before\":"+quote(before)+",\"after\":"+quote(after)+"},\"requests\":500,\"batchMs\":"+ms+"}");
    }
}
