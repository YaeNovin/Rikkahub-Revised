"""Run independent calendar/timezone references and source-backed data QA."""
from pathlib import Path
import json
import subprocess
from local_build_resources import load_resources

ROOT=Path(__file__).resolve().parents[1]
OUT=ROOT/'build/entertainment-aux-20261203'

def main():
    resources=load_resources(ROOT);assert resources
    reference=json.loads((OUT/'reference-data.json').read_text(encoding='utf-8'))
    (OUT/'dates.txt').write_text('\n'.join(x['date']for x in reference['calendar'])+'\n',encoding='utf-8')
    (OUT/'timecases.txt').write_text('\n'.join(','.join([x['id'],x['local'],x['zone']])for x in reference['timezones'])+'\n',encoding='utf-8')
    stdlib=list((Path(resources['gradleUserHome'])/'caches/modules-2/files-2.1/org.jetbrains.kotlin/kotlin-stdlib/2.4.10').glob('*/*.jar'));assert len(stdlib)==1
    jar=ROOT/'build/entertainment-eval-20261203/tyme/tyme4kt-jvm-1.5.2.jar'
    cp=str(jar)+';'+str(stdlib[0]);classes=OUT/'classes';classes.mkdir(exist_ok=True)
    java=Path(resources['javaHome'])/'bin'
    subprocess.run([str(java/'javac.exe'),'-encoding','UTF-8','-cp',cp,'-d',str(classes),str(ROOT/'scripts/entertainment-probe/AuxiliaryProbe.java')],check=True,cwd=ROOT)
    result=subprocess.check_output([str(java/'java.exe'),'-Dfile.encoding=UTF-8','-cp',str(classes)+';'+cp,'AuxiliaryProbe',str(OUT/'dates.txt'),str(OUT/'timecases.txt')],cwd=ROOT)
    (OUT/'jvm-results.json').write_text(json.dumps(json.loads(result),ensure_ascii=False,indent=2)+'\n',encoding='utf-8')
    return subprocess.call(['node',str(ROOT/'scripts/verify-entertainment-auxiliary.cjs')],cwd=ROOT)

if __name__=='__main__':raise SystemExit(main())
