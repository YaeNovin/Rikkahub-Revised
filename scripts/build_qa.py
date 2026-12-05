"""Build/test QA with the local Gradle toolchain; no PowerShell dependency."""
from __future__ import annotations

import argparse
from dataclasses import replace
import json
import os
from pathlib import Path
import re
import subprocess
import sys
import time
from local_build_resources import load_resources, android_tool_paths
from build_memory import build_slot, plan_memory, read_host_memory

ROOT = Path(__file__).resolve().parents[1]
NETWORK_FAILURE = re.compile(
    r"plugin .* was not found|could not resolve|could not get resource|could not download|"
    r"connection reset|connection timed out|unknownhost|temporary failure|failed to connect|received fatal alert",
    re.IGNORECASE,
)


def run_attempts(command, environment, reports, args, memory_plan) -> int:
    for attempt in range(1, args.max_attempts + 1):
        current = read_host_memory()
        headroom = (min(current.available_mib, current.commit_available_mib)
                    if current.commit_available_mib is not None else current.available_mib) if current else None
        launch_plan = replace(memory_plan, memory=current, headroom_mib=headroom)
        (reports / f'memory-attempt-{attempt}.json').write_text(
            json.dumps(launch_plan.as_dict(), indent=2) + '\n', encoding='utf-8')
        if not launch_plan.enough_memory and not args.allow_low_memory:
            print('Memory headroom fell below the planned reserve; no new Gradle process was started.', flush=True)
            return 2
        print(f"Gradle attempt {attempt}/{args.max_attempts}; logs: {reports}", flush=True)
        network_error = False
        with (reports / f"attempt-{attempt}.log").open("w", encoding="utf-8") as log:
            with subprocess.Popen(command, cwd=ROOT, env=environment, stdout=subprocess.PIPE,
                                  stderr=subprocess.STDOUT, text=True, encoding="utf-8", errors="replace") as process:
                assert process.stdout is not None
                for line in process.stdout:
                    print(line, end="", flush=True)
                    log.write(line)
                    network_error |= bool(NETWORK_FAILURE.search(line))
                result = process.wait()
        if result == 0 or not network_error or args.offline or attempt == args.max_attempts:
            return result
        time.sleep(min(15 * attempt, 45))
    return 1

def main(argv: list[str] | None = None) -> int:
    # Windows' redirected console can default to GBK. Vite/Gradle emit symbols
    # such as checkmarks which must not terminate the build's output consumer.
    for stream in (sys.stdout, sys.stderr):
        if hasattr(stream, 'reconfigure'):
            stream.reconfigure(encoding='utf-8', errors='replace')
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("tasks", nargs="*", default=[":app:assembleQa"])
    parser.add_argument("--offline", action="store_true")
    parser.add_argument("--refresh-dependencies", action="store_true")
    parser.add_argument("--max-attempts", type=int, default=3)
    parser.add_argument("--max-workers", type=int, default=1)
    parser.add_argument("--heap-mib", type=int, help="Explicit Gradle heap (1024..4096 MiB); low values suit small tasks")
    parser.add_argument("--allow-low-memory", action="store_true", help="Override the headroom check; limits still apply")
    parser.add_argument("--print-plan", action="store_true", help="Print the memory plan without starting Gradle")
    parser.add_argument("--gradle", type=Path)
    parser.add_argument("--java-home", type=Path)
    parser.add_argument("--gradle-user-home", type=Path)
    parser.add_argument("--init-script", type=Path, action="append", default=[])
    parser.add_argument("--tests", action="append", default=[])
    parser.add_argument("--performance-probe", action="store_true", help="Use the isolated debug renderperf package")
    args = parser.parse_args(argv)
    if args.offline and args.refresh_dependencies:
        parser.error("--offline and --refresh-dependencies cannot be combined")
    if args.max_attempts < 1 or args.max_workers < 1:
        parser.error("attempt and worker counts must be positive")
    tasks = args.tasks or [":app:assembleQa"]
    # Old wrappers used to pass JVM overrides after '--'. They could otherwise
    # silently defeat the common budget or start a second compiler daemon.
    if any(value.startswith(('-Dorg.gradle.jvmargs=', '-Pkotlin.compiler.execution.strategy=',
                             '-Pandroid.experimental.lint.heapSize=')) for value in tasks):
        parser.error('Use --heap-mib instead of raw JVM/compiler/Lint memory overrides')
    try:
        memory_plan = plan_memory(read_host_memory(), tasks, heap_mib=args.heap_mib, workers=args.max_workers)
    except ValueError as error:
        parser.error(str(error))
    if args.print_plan:
        print(json.dumps(memory_plan.as_dict(), indent=2))
        return 0
    if not memory_plan.enough_memory and not args.allow_low_memory:
        parser.error(f'Insufficient memory headroom: {memory_plan.headroom_mib} MiB available; '
                     f'need about {memory_plan.estimated_peak_mib + memory_plan.reserve_mib} MiB '
                     '(JVMs plus system reserve). Close idle apps, then retry. No build was started.')
    resources = load_resources(ROOT)
    gradle = args.gradle or (Path(resources['gradle']) if resources else ROOT / ("gradlew.bat" if os.name == "nt" else "gradlew"))
    if not gradle.is_file():
        parser.error(f"Gradle executable not found: {gradle}")
    environment = os.environ.copy()
    node_options = environment.get('NODE_OPTIONS', '')
    node_options = re.sub(r'--max[-_]old[-_]space[-_]size(?:=|\s+)\d+', '', node_options).strip()
    environment['NODE_OPTIONS'] = (node_options + f' --max-old-space-size={memory_plan.node_heap_mib}').strip()
    java_home = args.java_home or (Path(resources['javaHome']) if resources else None)
    gradle_user_home = args.gradle_user_home or (Path(resources['gradleUserHome']) if resources else None)
    if java_home:
        environment["JAVA_HOME"] = str(java_home.resolve())
    if gradle_user_home:
        environment["GRADLE_USER_HOME"] = str(gradle_user_home.resolve())
    if resources:
        environment['RIKKAHUB_BUILD_RESOURCES'] = resources['root']
        environment['ANDROID_HOME'] = resources['androidSdk']
        environment['ANDROID_SDK_ROOT'] = resources['androidSdk']
        environment['PATH'] = os.pathsep.join([*android_tool_paths(resources['androidSdk']), environment.get('PATH', '')])
        print(f"Local build resources: {resources['root']}", flush=True)
    command = [str(gradle.resolve()), *tasks,
               "--no-configuration-cache", "--no-daemon", "--console=plain",
               f"--max-workers={memory_plan.workers}", *memory_plan.gradle_arguments(),
               '-I', str(ROOT / 'scripts/build-memory.init.gradle')]
    if args.offline:
        command.append("--offline")
    if args.performance_probe:
        command.append("-Prikkahub.performanceProbe=true")
    if args.refresh_dependencies:
        command.append("--refresh-dependencies")
    if resources:
        command.extend(['-I', str(ROOT / 'scripts/local_build_resources.init.gradle')])
        agp = re.search(r'^agp\s*=\s*"([^"]+)"', (ROOT / 'gradle/libs.versions.toml').read_text(encoding='utf-8'), re.MULTILINE)
        if agp and agp[1] == resources.get('agpVersion') and Path(resources.get('aapt2', '')).is_file():
            command.append('-Pandroid.aapt2FromMavenOverride=' + resources['aapt2'])
    for init_script in args.init_script:
        command.extend(["-I", str(init_script.resolve())])
    for pattern in args.tests:
        command.extend(["--tests", pattern])
    reports = ROOT / "build/reports/qa-build" / time.strftime("%Y%m%d-%H%M%S")
    reports.mkdir(parents=True, exist_ok=True)
    (reports / 'memory-plan.json').write_text(json.dumps(memory_plan.as_dict(), indent=2) + '\n', encoding='utf-8')
    print(f'Memory budget: Gradle {memory_plan.heap_mib} MiB, Lint {memory_plan.lint_heap_mib} MiB, '
          f'test {memory_plan.test_heap_mib} MiB, {memory_plan.workers} worker(s); Kotlin in-process', flush=True)
    lock_root = gradle_user_home or ROOT / 'build'
    try:
        with build_slot(lock_root / 'rikkahub-build.lock'):
            return run_attempts(command, environment, reports, args, memory_plan)
    except RuntimeError as error:
        print(str(error), file=sys.stderr)
        return 2

if __name__ == "__main__":
    sys.exit(main())
