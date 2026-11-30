// Local deterministic feasibility probe. Never added to the model's runtime capabilities.
const fs=require('node:fs'),path=require('node:path'),assert=require('node:assert/strict');
const dir=path.resolve(process.argv[2]||'build/reports/astronomy-engine-evaluation');
const A=require(path.join(dir,'astronomy.js'));
const downloadedReference=path.join(dir,'horizons-reference.json');
const referenceFile=fs.existsSync(downloadedReference)?downloadedReference:path.join(__dirname,'fixtures/astronomy-horizons-20261129.json');
const refs=fs.existsSync(referenceFile)?JSON.parse(fs.readFileSync(referenceFile,'utf8')):[];
const radians=Math.PI/180;
function separation(a,b){const p=a.dec*radians,q=b.dec*radians,d=(a.ra-b.ra)*radians;return Math.acos(Math.min(1,Math.max(-1,Math.sin(p)*Math.sin(q)+Math.cos(p)*Math.cos(q)*Math.cos(d))))/radians*3600;}
const results=[];
for(const ref of refs){
  const time=new A.AstroTime(new Date(ref.date)),vector=A.GeoVector(ref.body,time,false),equator=A.EquatorFromVector(vector);
  const delta=separation({ra:equator.ra*15,dec:equator.dec},{ra:ref.raDeg,dec:ref.decDeg});
  assert(delta<60,ref.body+' exceeds the limited 1 arcminute comparison: '+delta);
  const transformed=A.RotateVector(A.Rotation_EQJ_EQD(time),vector),back=A.RotateVector(A.Rotation_EQD_EQJ(time),transformed);
  const residual=Math.hypot(back.x-vector.x,back.y-vector.y,back.z-vector.z);
  assert(residual<1e-10);
  results.push({body:ref.body,angularSeparationArcsec:delta,roundTripVectorResidualAu:residual,utDays:time.ut,ttDays:time.tt,
    distinction:'Engine EQJ versus Horizons ICRF; no assertion that these frames are identical.'});
}
const observer=new A.Observer(30,120,10),time=new A.AstroTime(new Date('2026-11-29T00:00:00Z'));
// Independent algebraic round-trip checks still run if authoritative network references are unavailable.
const transforms=[];
for(const body of ['Sun','Moon','Mars']){
 const v=A.GeoVector(body,time,false),back=A.RotateVector(A.Rotation_EQD_EQJ(time),A.RotateVector(A.Rotation_EQJ_EQD(time),v));
 const residual=Math.hypot(v.x-back.x,v.y-back.y,v.z-back.z);assert(residual<1e-10);transforms.push({body,roundTripResidualAu:residual});
}
const start=performance.now();let samples=0;
for(let i=0;i<96;i++){
  const t=time.AddDays(i/96),eq=A.Equator('Sun',t,observer,true,true),hor=A.Horizon(t,observer,eq.ra,eq.dec,'normal');
  assert(hor.azimuth>=0&&hor.azimuth<360&&hor.altitude>=-90&&hor.altitude<=90);samples++;
}
const output={version:'2.1.19',implementation:'JavaScript / Node',results,transforms,authoritativeReferenceCompared:refs.length>0,samples,elapsedMs:performance.now()-start,
  runtimeBundled:false,limitations:['UTC approximates UT1; TT uses the engine Delta-T model.','Only the listed bodies/dates compared; not a general accuracy certification.','EQJ, EQD and ICRS are not interchangeable labels.','No authoritative leap-second/EOP service or spacecraft navigation guarantee.']};
fs.writeFileSync(path.join(dir,'results.json'),JSON.stringify(output,null,2));console.log(JSON.stringify(output));
