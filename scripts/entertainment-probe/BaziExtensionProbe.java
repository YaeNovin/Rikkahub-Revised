import com.tyme.solar.*;
import com.tyme.lunar.*;
import com.tyme.eightchar.*;
import com.tyme.eightchar.provider.*;
import com.tyme.eightchar.provider.impl.*;
import com.tyme.sixtycycle.*;
import com.tyme.enums.*;
import java.util.*;

/** Exercises the existing unmodified 1.5.2 artifact, outside Android. */
public class BaziExtensionProbe {
    static int checks;
    static void check(boolean ok, String label) { if (!ok) throw new AssertionError(label); checks++; }
    static String json(Object x) {
        if(x==null)return "null";
        if(x instanceof Number || x instanceof Boolean)return x.toString();
        if(x instanceof Map<?,?> m)return "{"+String.join(",",m.entrySet().stream().map(e->json(e.getKey())+":"+json(e.getValue())).toList())+"}";
        if(x instanceof Collection<?> c)return "["+String.join(",",c.stream().map(BaziExtensionProbe::json).toList())+"]";
        return "\""+x.toString().replace("\\","\\\\").replace("\"","\\\"").replace("\n","\\n").replace("\r","\\r")+"\"";
    }
    static List<String> pillars(SolarTime s) {
        EightChar e=s.getLunarHour().getEightChar();
        return List.of(e.getYear().toString(),e.getMonth().toString(),e.getDay().toString(),e.getHour().toString());
    }
    static Map<String,Object> sample(String id,SolarTime s) {
        var old=LunarHour.Companion.getProvider();
        try {
            LunarHour.Companion.setProvider(new DefaultEightCharProvider());
            var a=pillars(s);
            LunarHour.Companion.setProvider(new LunarSect2EightCharProvider());
            var b=pillars(s);
            LunarDay l=s.getLunarHour().getLunarDay();
            return Map.of("id",id,"clock",s.toString(),"ymdhms",List.of(s.getYear(),s.getMonth(),s.getDay(),s.getHour(),s.getMinute(),s.getSecond()),
                "zi23",a,"midnight",b,"lunar",List.of(l.getYear(),l.getMonth(),l.getDay()));
        } finally {LunarHour.Companion.setProvider(old);}
    }
    public static void main(String[] args) {
        System.setOut(new java.io.PrintStream(System.out,true,java.nio.charset.StandardCharsets.UTF_8));
        var priorP=LunarHour.Companion.getProvider(); var priorC=ChildLimit.Companion.getProvider();
        var rows=new ArrayList<Map<String,Object>>();var terms=new ArrayList<Map<String,Object>>();
        var relations=new ArrayList<Map<String,Object>>();var onset=new ArrayList<Map<String,Object>>();
        long start=System.nanoTime();
        try {
            for(int year:new int[]{1901,1950,1986,1991,2000,2023,2024,2057,2100})for(int month=1;month<=12;month++)
                rows.add(sample("ordinary-"+year+"-"+month,SolarTime.fromYmdHms(year,month,15,12,30,0)));
            for(int[] v:new int[][]{{2023,1,22,22,59,59},{2023,1,22,23,0,0},{2023,1,22,23,30,0},{2023,1,23,0,0,0},{2000,2,29,12,0,0}})
                rows.add(sample("boundary-"+Arrays.toString(v),SolarTime.fromYmdHms(v[0],v[1],v[2],v[3],v[4],v[5])));
            for(int year:new int[]{1901,2000,2024,2057,2100})for(int i=0;i<24;i++) {
                SolarTerm t=SolarTerm.fromIndex(year,i);SolarTime clock=t.getJulianDay().getSolarTime();
                terms.add(Map.of("year",year,"name",t.toString(),"jie",t.isJie(),"clock",clock.toString(),"jd",t.getJulianDay().getDay()));
                if(year==2024 && t.toString().equals("立春")) {
                    rows.add(sample("lichun-minus60s",clock.next(-60)));rows.add(sample("lichun-plus60s",clock.next(60)));
                }
            }
            for(int i=0;i<10;i++) {
                var a=HeavenStem.fromIndex(i);check(a.getCombine().getCombine().equals(a),"stem pair involution");
                relations.add(Map.of("kind","stem_combine","a",a.toString(),"b",a.getCombine().toString(),"candidate",a.combine(a.getCombine()).toString()));
            }
            for(int i=0;i<12;i++) {
                var a=EarthBranch.fromIndex(i);
                check(a.getOpposite().getOpposite().equals(a),"opposite involution");
                check(a.getCombine().getCombine().equals(a),"branch pair involution");
                check(a.getHarm().getHarm().equals(a),"harm involution");
                relations.add(Map.of("kind","branch","a",a.toString(),"combine",a.getCombine().toString(),"opposite",a.getOpposite().toString(),"harm",a.getHarm().toString()));
            }
            ChildLimitProvider[] providers={new DefaultChildLimitProvider(),new China95ChildLimitProvider(),new LunarSect1ChildLimitProvider(),new LunarSect2ChildLimitProvider()};
            LunarHour.Companion.setProvider(new DefaultEightCharProvider());
            for(var p:providers)for(var gender:Gender.values()) {
                ChildLimit.Companion.setProvider(p);
                var c=ChildLimit.fromSolarTime(SolarTime.fromYmdHms(2000,2,29,12,0,0),gender);
                var decades=new ArrayList<Object>();var minor=new ArrayList<Object>();
                for(int i=0;i<3;i++) {
                    var d=c.getStartDecadeFortune().next(i);var f=c.getStartFortune().next(i);
                    decades.add(Map.of("value",d.getSixtyCycle().toString(),"startAge",d.getStartAge(),"endAge",d.getEndAge()));
                    minor.add(Map.of("value",f.getSixtyCycle().toString(),"year",f.getSixtyCycleYear().getYear(),"age",f.getAge()));
                    check(d.getEndAge()-d.getStartAge()==9,"decade length");
                }
                onset.add(Map.of("provider",p.getClass().getSimpleName(),"gender",gender.toString(),"forward",c.isForward(),"end",c.getEndTime().toString(),"decades",decades,"minor",minor));
            }
            var months=SixtyCycleYear.fromYear(2024).getMonths();check(months.size()==12,"12 solar term months");
            var leap=LunarDay.fromYmd(2023,-2,1).getSolarDay();check(leap.toString().equals("2023年3月22日"),"leap conversion");
            var three=SolarTime.fromYmdHms(2024,1,15,12,0,0).getLunarHour().getLunarDay().getThreePillars();
            check(three.getDay()!=null,"three pillars without hour");
            boolean rejected=false;try{SolarTime.fromYmdHms(2023,2,29,12,0,0);}catch(Exception ex){rejected=true;}
            check(rejected,"invalid Gregorian date rejected");
            System.out.println(json(Map.of("engine","Tyme Kotlin 1.5.2","checks",checks,"rows",rows,"terms",terms,"relations",relations,"onset",onset,
                "extensions",Map.of("months",months.stream().map(Object::toString).toList(),"leapRoundTrip",leap.toString(),"threePillars",three.toString()),"elapsedMs",(System.nanoTime()-start)/1e6)));
        } finally {LunarHour.Companion.setProvider(priorP);ChildLimit.Companion.setProvider(priorC);}
    }
}
