"""Run local JVM/native/Node/browser probes; third-party artifacts stay in build/."""
from __future__ import annotations
import argparse
import hashlib
import json
import os
from pathlib import Path
import shutil
import subprocess
import sys

from local_build_resources import load_resources

ROOT=Path(__file__).resolve().parents[1]
OUT=ROOT/'build/bazi-libraries-20261208'


def run(command, **kwargs):
    result=subprocess.run(command,cwd=ROOT,encoding='utf-8',errors='replace',capture_output=True,timeout=180,**kwargs)
    if result.returncode:
        raise RuntimeError(str(command[0])+' failed\n'+result.stdout[-5000:]+result.stderr[-5000:])
    return result.stdout


def main():
    sys.stdout.reconfigure(encoding='utf-8', errors='replace')
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--browser',action='store_true')
    args=parser.parse_args()
    results=OUT/'results';results.mkdir(parents=True,exist_ok=True)
    resources=load_resources(ROOT);assert resources
    jdk=Path(resources['javaHome'])/'bin'
    jar=ROOT/'third_party/tyme4kt/tyme4kt-jvm-1.5.2.jar'
    assert hashlib.sha256(jar.read_bytes()).hexdigest()=='ed920ecf112009aec7e46116062115ce80ec6324fafaad257f64a36cbd91063b'
    stdlib=list((Path(resources['gradleUserHome'])/'caches/modules-2/files-2.1/org.jetbrains.kotlin/kotlin-stdlib/2.4.10').glob('*/*.jar'))
    assert len(stdlib)==1
    cp=str(jar)+os.pathsep+str(stdlib[0])
    run([str(jdk/'javac.exe'),'-encoding','UTF-8','-cp',cp,'-d',str(results),'scripts/entertainment-probe/BaziExtensionProbe.java'])
    tyme=run([str(jdk/'java.exe'),'-Xmx256m','-cp',str(results)+os.pathsep+cp,'BaziExtensionProbe'])
    (results/'tyme.json').write_text(tyme,encoding='utf-8')
    cases=json.loads(tyme)['rows']
    print('Tyme extension checks:',json.loads(tyme)['checks'],flush=True)

    # This machine has Python 3.12/3.14, while sxtwl 2.0.7 Windows wheels stop at 3.11.
    # Build the unmodified C++ core using the existing Visual Studio toolchain instead.
    vcvars=Path('C:/Program Files/Microsoft Visual Studio/18/Insiders/VC/Auxiliary/Build/vcvars64.bat')
    assert vcvars.is_file(),'MSVC vcvars64.bat missing'
    source=OUT/'vendor/sxtwl/src'
    native=results/'sxtwl';native.mkdir(exist_ok=True)
    command=['cl.exe','/nologo','/std:c++17','/EHsc','/O2','/utf-8','/I'+str(source),
        str(ROOT/'scripts/entertainment-probe/SxtwlProbe.cpp'),
        *[str(source/n) for n in ['sxtwl.cpp','day.cpp','SSQ.cpp','JD.cpp','eph.cpp']],
        '/Fe:'+str(native/'sxtwl-probe.exe')]
    # Controlled argument list, one native shell for vcvars and compilation; no file operations.
    text='@echo off\ncall "'+str(vcvars)+'"\nif errorlevel 1 exit /b 1\n'+subprocess.list2cmdline(command)+'\n'
    batch=native/'build-probe.cmd';batch.write_text(text,encoding='utf-8')
    r=subprocess.run(['cmd.exe','/d','/c',str(batch)],cwd=native,capture_output=True,encoding='utf-8',errors='replace',timeout=180)
    (native/'compile.log').write_text(r.stdout+r.stderr,encoding='utf-8')
    if r.returncode:raise RuntimeError(r.stdout[-4000:]+r.stderr[-4000:])
    input_text='\n'.join('row'+str(i)+' '+' '.join(map(str,row['ymdhms'])) for i,row in enumerate(cases))+'\n'
    output=run([str(native/'sxtwl-probe.exe')],input=input_text)
    (results/'sxtwl.json').write_text(output,encoding='utf-8')
    print('sxtwl native rows:',len(json.loads(output)['rows']),flush=True)
    node=shutil.which('node');assert node
    for zone in ['UTC','Asia/Shanghai','America/New_York']:
        env={**os.environ,'TZ':zone}
        report=run([node,'scripts/entertainment-probe/bazi-libraries.cjs'],env=env)
        print(report.strip(),flush=True)
    if args.browser:
        print(run([node,'scripts/entertainment-probe/bazi-libraries-browser.cjs']).strip(),flush=True)


if __name__=='__main__':main()
