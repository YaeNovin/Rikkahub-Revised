"""Plan bounded build JVMs from physical and commit headroom, without global changes."""
from __future__ import annotations

from dataclasses import asdict, dataclass
from contextlib import contextmanager
import ctypes
import os
from pathlib import Path

MIB = 1024 * 1024


@contextmanager
def build_slot(path: Path):
    """One bounded build per shared cache; OS releases the lock after a crash."""
    path.parent.mkdir(parents=True, exist_ok=True)
    with path.open('a+b') as lock:
        if path.stat().st_size == 0:
            lock.write(b'0')
            lock.flush()
        lock.seek(0)
        try:
            if os.name == 'nt':
                import msvcrt
                msvcrt.locking(lock.fileno(), msvcrt.LK_NBLCK, 1)
            else:
                import fcntl
                fcntl.flock(lock.fileno(), fcntl.LOCK_EX | fcntl.LOCK_NB)
        except OSError as error:
            raise RuntimeError('Another bounded build is using this cache; finish it before starting another.') from error
        try:
            yield
        finally:
            lock.seek(0)
            if os.name == 'nt':
                msvcrt.locking(lock.fileno(), msvcrt.LK_UNLCK, 1)
            else:
                fcntl.flock(lock.fileno(), fcntl.LOCK_UN)


@dataclass(frozen=True)
class HostMemory:
    total_mib: int
    available_mib: int
    commit_available_mib: int | None = None
    source: str = 'unknown'


def read_host_memory() -> HostMemory | None:
    if os.name == 'nt':
        class MemoryStatus(ctypes.Structure):
            _fields_ = [('length', ctypes.c_ulong), ('load', ctypes.c_ulong)] + [
                (name, ctypes.c_ulonglong) for name in (
                    'total_phys', 'avail_phys', 'total_pagefile', 'avail_pagefile',
                    'total_virtual', 'avail_virtual', 'avail_extended_virtual')]
        status = MemoryStatus()
        status.length = ctypes.sizeof(status)
        if not ctypes.windll.kernel32.GlobalMemoryStatusEx(ctypes.byref(status)):
            return None
        return HostMemory(status.total_phys // MIB, status.avail_phys // MIB,
                          status.avail_pagefile // MIB, 'Windows GlobalMemoryStatusEx')
    try:
        values = {}
        for line in Path('/proc/meminfo').read_text().splitlines():
            key, value = line.split(':', 1)
            values[key] = int(value.split()[0]) // 1024
        return HostMemory(values['MemTotal'], values['MemAvailable'], source='Linux meminfo')
    except (OSError, KeyError, ValueError):
        return None


@dataclass(frozen=True)
class BuildMemoryPlan:
    heap_mib: int
    metaspace_mib: int
    code_cache_mib: int
    lint_heap_mib: int
    test_heap_mib: int
    node_heap_mib: int
    workers: int
    reserve_mib: int
    estimated_peak_mib: int
    headroom_mib: int | None
    lint: bool
    memory: HostMemory | None

    @property
    def enough_memory(self) -> bool:
        return self.headroom_mib is None or self.headroom_mib >= self.estimated_peak_mib + self.reserve_mib

    def as_dict(self) -> dict:
        return {**asdict(self), 'enough_memory': self.enough_memory,
                'note': 'Heap limits are not process RSS or a hard total-memory limit.'}

    def gradle_arguments(self) -> list[str]:
        return [
            f'-Dorg.gradle.jvmargs=-Xmx{self.heap_mib}m -XX:MaxMetaspaceSize={self.metaspace_mib}m '
            f'-XX:ReservedCodeCacheSize={self.code_cache_mib}m -Dfile.encoding=UTF-8',
            '-Dorg.gradle.parallel=false',
            '-Pkotlin.compiler.execution.strategy=in-process',
            f'-Pandroid.experimental.lint.heapSize={self.lint_heap_mib}m',
            f'-Prikkahub.testHeapMiB={self.test_heap_mib}',
        ]


def plan_memory(memory: HostMemory | None, tasks: list[str], *, heap_mib: int | None = None,
                workers: int = 1) -> BuildMemoryPlan:
    if workers < 1 or workers > 4:
        raise ValueError('Worker count must be between 1 and 4')
    if heap_mib is not None and not 1024 <= heap_mib <= 4096:
        raise ValueError('Gradle heap must be between 1024 and 4096 MiB')
    lint = any('lint' in task.lower() or task.rsplit(':', 1)[-1] == 'check' for task in tasks)
    headroom = (min(memory.available_mib, memory.commit_available_mib)
                if memory.commit_available_mib is not None else memory.available_mib) if memory else None
    # Conservative fallback is also the lower tier on this 16 GiB workstation.
    chosen_heap = 3072 if headroom is not None and headroom >= 7168 and not lint else 2048
    heap = heap_mib if heap_mib is not None else chosen_heap
    lint_heap = 1536 if headroom is not None and headroom >= 8192 else 1024
    reserve = 1536 if memory is None else max(1536, min(3072, memory.total_mib // 10))
    # Account for the daemon's non-heap/native state plus one child task/Node.
    # Lint may fork a worker JVM alongside Gradle; worker count multiplies it.
    child = lint_heap + 512 if lint else 512
    peak = heap + 768 + 192 + 384 + child * workers
    return BuildMemoryPlan(heap, 768, 192, lint_heap, 384, 512, workers,
                           reserve, peak, headroom, lint, memory)


def main() -> None:
    import argparse
    import json
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('tasks', nargs='*', default=[':app:assembleQa'])
    args = parser.parse_args()
    print(json.dumps(plan_memory(read_host_memory(), args.tasks).as_dict(), indent=2))


if __name__ == '__main__':
    main()
