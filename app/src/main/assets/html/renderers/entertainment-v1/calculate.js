/* App-owned bounded adapters. No network, user expressions, timezone inference or random clock. */
(function(g){'use strict';
const signs=['白羊座','金牛座','双子座','巨蟹座','狮子座','处女座','天秤座','天蝎座','射手座','摩羯座','水瓶座','双鱼座'];
const ids=['aries','taurus','gemini','cancer','leo','virgo','libra','scorpio','sagittarius','capricorn','aquarius','pisces'];
const bodies=['Sun','Moon','Mercury','Venus','Mars','Jupiter','Saturn','Uranus','Neptune','Pluto'];
const labels=['太阳','月亮','水星','金星','火星','木星','土星','天王星','海王星','冥王星'];
const mod=x=>(x%360+360)%360;
function random(seed){let s=2166136261;for(const c of seed)s=Math.imul(s^c.charCodeAt(0),16777619)>>>0;return()=>{s+=0x6D2B79F5;let t=Math.imul(s^(s>>>15),1|s);t^=t+Math.imul(t^(t>>>7),61|t);return((t^(t>>>14))>>>0)/4294967296;};}
function daily(d){
 const sign=signs[ids.indexOf(d.sign)];if(!sign)throw Error('Unknown sign');
 const grammar={origin:['#mood#。今日小任务：#task#。'],mood:['给灵感留一个位置','把节奏放慢半拍','适合完成一件小事','试着从另一个角度看故事'],task:['为虚构的小镇起个名字','找一处蓝色并记录下来','给未来的自己写一句话','把一个旧点子改成三行诗']};
 tracery.setRng(random(d.date+'|'+d.sign+'|'+d.seed));
 try{return{engine:'Tracery 2.8.4 / daily-grammar-v1',sign,date:d.date,seed:d.seed,text:tracery.createGrammar(grammar).flatten('#origin#'),basis:'每日趣味灵感；不是天象计算或运势预测'};}
 finally{tracery.setRng(Math.random);}
}
function astrology(d){
 const A=g.Astronomy,date=new Date(d.time.utc);if(!Number.isFinite(date.getTime()))throw Error('Invalid UTC instant');
 const planets=bodies.map((id,i)=>{const p=A.Ecliptic(A.GeoVector(id,date,true));return{id,label:labels[i],longitude:mod(p.elon),latitude:p.elat,sign:signs[Math.floor(mod(p.elon)/30)],degree:mod(p.elon)%30};});
 let ascendant=null,cusps=[],houseSystem=d.houses,houseNote='无宫位；不推测出生地点或时刻';
 if(houseSystem!=='none'&&Math.abs(d.latitude)<66){
  const rad=Math.PI/180,theta=(A.SiderealTime(date)*15+d.longitude)*rad,phi=d.latitude*rad;
  const rotation=A.Rotation_ECT_EQD(date),time=A.MakeTime(date);
  const x=A.RotateVector(rotation,new A.Vector(1,0,0,time)),y=A.RotateVector(rotation,new A.Vector(0,1,0,time));
  const zen=[Math.cos(phi)*Math.cos(theta),Math.cos(phi)*Math.sin(theta),Math.sin(phi)];
  const dot=v=>zen[0]*v.x+zen[1]*v.y+zen[2]*v.z;
  let angle=Math.atan2(-dot(x),dot(y)),v=A.RotateVector(rotation,new A.Vector(Math.cos(angle),Math.sin(angle),0,time));
  if(-Math.sin(theta)*v.x+Math.cos(theta)*v.y<0)angle+=Math.PI;
  ascendant=mod(angle/rad);const start=houseSystem==='whole_sign'?Math.floor(ascendant/30)*30:ascendant;
  cusps=Array.from({length:12},(_,i)=>mod(start+i*30));
  houseNote=houseSystem==='whole_sign'?'整宫制；地平交点上升点单独标示':'等宫制；从上升点起每宫30°';
 }else if(houseSystem!=='none'){houseSystem='none';houseNote='纬度绝对值≥66°，本版省略宫位与上升点；行星位置不受影响';}
 const aspects=[];for(let i=0;i<planets.length;i++)for(let j=i+1;j<planets.length;j++){
  const separation=Math.abs(mod(planets[i].longitude-planets[j].longitude+180)-180);
  const target=[0,60,90,120,180].find(a=>Math.abs(separation-a)<=6);
  if(target!==undefined)aspects.push({a:bodies[i],b:bodies[j],angle:target,separation,orb:Math.abs(separation-target),maxOrb:6});
 }
 return{engine:'Astronomy Engine 2.1.19',drawing:'AstroChart 3.0.2',basis:'热带黄道；地心视位置；日期黄道/春分点 ECT；光行时与光行差；UTC 输入，内部 UT/TT；经纬单位°',precision:'仅显示至0.01°；不是排盘精度保证。相位容许度固定6°，不含小行星、恒星黄道与Placidus。',planets,aspects,ascendant,cusps,houseSystem,houseNote};
}
g.RikkaEntertainment=Object.freeze({calculate:d=>d.kind==='astrology'?astrology(d):d.kind==='zodiac_daily'?daily(d):d.result,signs,ids});
})(globalThis);
