"""Build the Win7 x64 bootstrap with an MSVCRT-targeting MinGW-w64."""
from pathlib import Path
import re
import subprocess
import sys

source = Path(__file__).resolve().parent
build = Path(sys.argv[1]).resolve()
prefix = 'x86_64-w64-mingw32-'
build.mkdir(parents=True, exist_ok=True)
subprocess.run(['cmake', '-S', str(source), '-B', str(build), '-G', 'Ninja',
                '-DCMAKE_BUILD_TYPE=Release', '-DCMAKE_SYSTEM_NAME=Windows',
                '-DCMAKE_CXX_COMPILER=' + prefix + 'g++-posix',
                '-DCMAKE_RC_COMPILER=' + prefix + 'windres'], check=True)
subprocess.run(['cmake', '--build', str(build)], check=True)
exe = build / 'hpcl-compat.exe'
dump = subprocess.check_output([prefix + 'objdump', '-p', str(exe)], text=True)
(build / 'imports.txt').write_text(dump, encoding='utf-8')
dlls = {name.lower() for name in re.findall(r'DLL Name:\s*(\S+)', dump)}
allowed = {'kernel32.dll', 'msvcrt.dll', 'advapi32.dll', 'comctl32.dll',
           'comdlg32.dll', 'gdi32.dll', 'ole32.dll', 'shell32.dll', 'user32.dll',
           'shlwapi.dll', 'version.dll', 'ntdll.dll', 'ws2_32.dll'}
if not dlls or dlls - allowed:
    raise SystemExit('Review PE imports: ' + str(dlls - allowed))
for api in ('GetDpiForWindow', 'GetSystemTimePreciseAsFileTime', 'SetThreadDescription',
            'GetOverlappedResultEx', 'WaitOnAddress', 'GetTempPath2W', 'SetProcessDpiAwarenessContext',
            'SetDefaultDllDirectories', 'AddDllDirectory', 'GetCurrentThreadStackLimits',
            'GetSystemMetricsForDpi', 'GetDpiForSystem', 'GetThreadInformation'):
    if re.search(r'\b' + api + r'\b', dump):
        raise SystemExit('Review unsupported direct import: ' + api)
if 'pei-x86-64' not in dump or 'Windows GUI' not in dump:
    raise SystemExit('Expected GUI AMD64 PE')
print('Static PE checks only:', sorted(dlls))
