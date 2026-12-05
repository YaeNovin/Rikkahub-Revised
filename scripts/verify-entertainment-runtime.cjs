// Tests production adapters against the untouched engine and independent horizon geometry.
const fs=require('node:fs'),path=require('node:path'),vm=require('node:vm'),assert=require('node:assert/strict');
const root=path.resolve(__dirname,'..'),assets=path.join(root,'app/src/main/assets/html/renderers');
const c=vm.createContext({});c.window=c;c.self=c;
vm.runInContext(fs.readFileSync(path.join(assets,'entertainment-v1/astronomy-2.1.19.min.js'),'utf8'),c);
vm.runInContext('(function(){var module={exports:{}};'+fs.readFileSync(path.join(assets,'tracery-v1/tracery-grammar-2.8.4.js'),'utf8')+';globalThis.tracery=module.exports;})()',c);
vm.runInContext(fs.readFileSync(path.join(assets,'entertainment-v1/calculate.js'),'utf8'),c);
const calc=d=>JSON.parse(JSON.stringify(c.RikkaEntertainment.calculate(d))),A=c.Astronomy,results=[];
for(const utc of ['2000-01-01T12:00:00Z','2024-03-20T03:06:00Z','2024-06-20T20:51:00Z','2026-12-05T04:00:00Z'])for(const latitude of [31.23,-33.87,65,70])for(const houses of ['none','whole_sign','equal']){
 const input={kind:'astrology',time:{utc},latitude,longitude:121.47,houses},r=calc(input);
 assert.equal(r.planets.length,10);assert(r.planets.every(x=>x.longitude>=0&&x.longitude<360&&Number.isFinite(x.latitude)));
 if(latitude>=66||houses==='none'){assert.equal(r.cusps.length,0);assert.equal(r.ascendant,null);}
 else{
  assert.equal(r.cusps.length,12);
  const t=A.MakeTime((Date.parse(utc)-Date.parse('2000-01-01T12:00:00Z'))/86400000),angle=r.ascendant*Math.PI/180;
  const v=A.RotateVector(A.Rotation_ECT_EQD(t),new A.Vector(Math.cos(angle),Math.sin(angle),0,t));
  const eq=A.EquatorFromVector(v),h=A.Horizon(t,new A.Observer(latitude,121.47,0),eq.ra,eq.dec);
  assert(Math.abs(h.altitude)<1e-7,`Ascendant altitude ${h.altitude}`);assert(h.azimuth>0&&h.azimuth<180,`Must rise in east ${h.azimuth}`);
 }
 assert(r.aspects.every(a=>a.orb<=6&&a.maxOrb===6));assert(r.aspects.length<=45);results.push({utc,latitude,houses,sun:r.planets[0].longitude,asc:r.ascendant});
}
const equinox=results.find(r=>r.utc==='2024-03-20T03:06:00Z');assert(Math.min(equinox.sun,360-equinox.sun)<.02);
const solstice=results.find(r=>r.utc==='2024-06-20T20:51:00Z');assert(Math.abs(solstice.sun-90)<.02);
const cards=[];for(const sign of c.RikkaEntertainment.ids){const input={kind:'zodiac_daily',sign,date:'2026-12-05',seed:42};const a=calc(input),b=calc(input);assert.deepEqual(a,b);assert(a.text.length>10&&a.text.length<500);assert(!a.text.includes('#'));cards.push(a);}
assert.notEqual(calc({kind:'zodiac_daily',sign:'pisces',date:'2026-12-05',seed:42}).text,calc({kind:'zodiac_daily',sign:'pisces',date:'2026-12-05',seed:43}).text);
const out=path.join(root,'build/entertainment-runtime');fs.mkdirSync(out,{recursive:true});fs.writeFileSync(path.join(out,'calculation-results.json'),JSON.stringify({charts:results,cards},null,2));
console.log(`Passed ${results.length} chart cases, horizon/season checks, ${cards.length} deterministic zodiac cases.`);
