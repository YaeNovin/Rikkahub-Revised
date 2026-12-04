import com.tyme.solar.SolarTime;
import com.tyme.sixtycycle.SixtyCycle;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.time.zone.ZoneRulesProvider;
import java.util.*;

/** Real JDK ZoneRules and Tyme; all inputs are public reference dates or fixtures. */
public class AuxiliaryProbe {
    private static String q(String text) { return "\""+text.replace("\\","\\\\").replace("\"","\\\"")+"\""; }
    public static void main(String[] args) throws Exception {
        System.setOut(new java.io.PrintStream(System.out,true,StandardCharsets.UTF_8));
        List<String> days=new ArrayList<>();
        for(String line:Files.readAllLines(Path.of(args[0]),StandardCharsets.UTF_8)) {
            LocalDate d=LocalDate.parse(line);
            var lunar=SolarTime.fromYmdHms(d.getYear(),d.getMonthValue(),d.getDayOfMonth(),12,0,0).getLunarHour().getLunarDay();
            days.add("{\"date\":"+q(line)+",\"lunar\":["+lunar.getYear()+","+lunar.getMonth()+","+lunar.getDay()+"]}");
        }
        List<String> times=new ArrayList<>();
        for(String line:Files.readAllLines(Path.of(args[1]),StandardCharsets.UTF_8)) {
            String[] fields=line.split(",");ZoneId zone=ZoneId.of(fields[2]);LocalDateTime local=LocalDateTime.parse(fields[1]);
            List<String> instants=new ArrayList<>();for(ZoneOffset offset:zone.getRules().getValidOffsets(local))instants.add(q(local.toInstant(offset).toString()));
            times.add("{\"id\":"+q(fields[0])+",\"zone\":"+q(fields[2])+",\"tzdb\":"+q(ZoneRulesProvider.getVersions(fields[2]).lastKey())+",\"validInstants\":["+String.join(",",instants)+"]}");
        }
        List<String> cycle=new ArrayList<>();for(int n=0;n<60;n++)cycle.add(q(new SixtyCycle(n).toString()));
        System.out.println("{\"calendar\":["+String.join(",",days)+"],\"timezones\":["+String.join(",",times)+"],\"sixtyCycle\":["+String.join(",",cycle)+"]}");
    }
}
