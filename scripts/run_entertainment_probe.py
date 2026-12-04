"""Run the independent JVM and Node evaluations against pinned original libraries."""
from __future__ import annotations
import json
from pathlib import Path
import subprocess
import sys
from local_build_resources import load_resources

ROOT = Path(__file__).resolve().parents[1]
OUT = ROOT/'build/entertainment-eval-20261203'
TYME_SHA256='ed920ecf112009aec7e46116062115ce80ec6324fafaad257f64a36cbd91063b'

def main():
    import hashlib
    resources=load_resources(ROOT)
    assert resources
    jar=OUT/'tyme/tyme4kt-jvm-1.5.2.jar'
    assert hashlib.sha256(jar.read_bytes()).hexdigest()==TYME_SHA256
    home=Path(resources['javaHome'])
    stdlib=list((Path(resources['gradleUserHome'])/'caches/modules-2/files-2.1/org.jetbrains.kotlin/kotlin-stdlib/2.4.10').glob('*/*.jar'))
    assert len(stdlib)==1
    classes=OUT/'tyme/classes';classes.mkdir(exist_ok=True)
    fixture=subprocess.check_output(['node','-e','console.log(require("./scripts/entertainment-probe/fixtures.cjs").calendar.map(x=>x.join(",")).join(String.fromCharCode(10)))'],cwd=ROOT)
    (OUT/'tyme/cases.csv').write_bytes(fixture)
    cp=str(jar)+';'+str(stdlib[0])
    subprocess.run([str(home/'bin/javac.exe'),'-encoding','UTF-8','-cp',cp,'-d',str(classes),str(ROOT/'scripts/entertainment-probe/TymeProbe.java')],check=True,cwd=ROOT)
    result=subprocess.check_output([str(home/'bin/java.exe'),'-Dfile.encoding=UTF-8','-cp',str(classes)+';'+cp,'TymeProbe',str(OUT/'tyme/cases.csv')],cwd=ROOT)
    payload=json.loads(result)
    (OUT/'tyme-results.json').write_text(json.dumps(payload,ensure_ascii=False,indent=2)+'\n',encoding='utf-8')
    print(json.dumps({'jvmRows':len(payload['rows']),'batchRequests':payload['requests'],'batchMs':payload['batchMs']}),flush=True)
    return subprocess.call(['node',str(ROOT/'scripts/verify-entertainment-libraries.cjs')],cwd=ROOT)

if __name__=='__main__':
    raise SystemExit(main())
