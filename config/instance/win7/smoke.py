"""Windows-only shell smoke tests. No user account, network or game required."""
import ctypes as c
from ctypes import wintypes as w
import hashlib
from pathlib import Path
import struct
import subprocess
import sys
import tempfile
import time

sys.stdout.reconfigure(encoding='utf-8')
ui = c.WinDLL('user32', use_last_error=True)
ui.FindWindowW.restype = w.HWND
ui.FindWindowW.argtypes = [w.LPCWSTR, w.LPCWSTR]
ui.GetDlgItem.restype = w.HWND
ui.GetDlgItem.argtypes = [w.HWND, c.c_int]
ui.SendMessageW.argtypes = [w.HWND, w.UINT, w.WPARAM, w.LPARAM]
ui.GetWindowThreadProcessId.argtypes = [w.HWND, c.POINTER(w.DWORD)]
ui.SetWindowTextW.argtypes = [w.HWND, w.LPCWSTR]
ui.GetWindowTextW.argtypes = [w.HWND, w.LPWSTR, c.c_int]
ui.PostMessageW.argtypes = [w.HWND, w.UINT, w.WPARAM, w.LPARAM]

def field(value):
    data = value.encode()
    return struct.pack('>I', len(data)) + data

def fixture(exe, title, large):
    stub = Path(sys.argv[1]).read_bytes()
    table = b''.join(map(field, [title, '1.20.1', 'Forge 47', 'ask', ':', ':']))
    table += struct.pack('>IIIQ', 0, 17, 2, len(stub))
    with exe.open('wb') as out:
        out.write(stub)
        for i, name in enumerate(['HPCL.jar', 'modpack.mrpack']):
            n = (1 << 32) + 1024 if large and i else 1
            # Only test PE mapping and the native window, never execute the dummy payload.
            out.seek(n - 1, 1)
            out.write(b'x')
            table += field(name) + struct.pack('>Q', n) + hashlib.sha256(b'x').digest()
        out.write(table + hashlib.sha256(table).digest() + struct.pack('>Q', len(table)) + b'HPCLW71!')

def test(folder, large):
    name = 'HPCL 验证 ' + str(time.time_ns())
    exe = folder / (name + '.exe')
    fixture(exe, name, large)
    proc = subprocess.Popen([str(exe)])
    try:
        for _ in range(200):
            hwnd = ui.FindWindowW('#32770', name)
            pid = w.DWORD()
            if hwnd:
                ui.GetWindowThreadProcessId(hwnd, c.byref(pid))
                if pid.value == proc.pid:
                    break
            if proc.poll() is not None:
                raise RuntimeError('Shell exited before dialog: ' + str(proc.returncode))
            time.sleep(0.05)
        else:
            raise RuntimeError('No native window')
        edit = ui.GetDlgItem(hwnd, 105)
        assert edit
        ui.SetWindowTextW(edit, 'x!')
        ui.SendMessageW(hwnd, 0x111, 1, 0)
        buf = c.create_unicode_buffer(256)
        ui.GetWindowTextW(ui.GetDlgItem(hwnd, 109), buf, len(buf))
        assert '用户名' in buf.value
        ui.PostMessageW(hwnd, 0x111, 2, 0)
        assert proc.wait(5) == 0
        print('PASS: native dialog, Unicode, name check and cancel, bytes', exe.stat().st_size)
    finally:
        if proc.poll() is None:
            proc.kill()
            proc.wait()

def direct(folder):
    """Use the real HPCL JAR and a local test entry point without shipping any game files."""
    import json, os, uuid
    name = 'HPCLTest'
    game = folder / '.minecraft'
    (game / 'saves').mkdir(parents=True)
    version = game / 'versions' / name
    version.mkdir(parents=True)
    path = folder / 'Probe.java'
    path.write_text('''import java.nio.file.*;
public class Probe {
 public static void main(String[] args) throws Exception {
   System.out.println("LWJGL Version: test");
   Files.writeString(Path.of(System.getenv("HPCL_TEST_OUTPUT")),String.join(",",args));
 }
}''')
    subprocess.run(['javac','--release','17',path.name],cwd=folder,check=True)
    jar = version / (name+'.jar')
    (folder/'version.json').write_text(json.dumps({'id':'1.20.5','name':'1.20.5','world_version':3837,'protocol_version':766,'stable':True}))
    subprocess.run(['jar','cf',str(jar.relative_to(folder)),'Probe.class','version.json'],cwd=folder,check=True)
    idx = game / 'assets' / 'indexes' / 'probe.json'
    idx.parent.mkdir(parents=True)
    idx.write_text('{"objects":{}}')
    meta = {'id':name,'type':'release','mainClass':'Probe','libraries':[],
            'assetIndex':{'id':'probe','url':'https://example.invalid/probe','size':idx.stat().st_size,
                          'sha1':hashlib.sha1(idx.read_bytes()).hexdigest(),'totalSize':0},
            'assets':'probe','javaVersion':{'component':'java-runtime-delta','majorVersion':21},
            'arguments':{'game':['${auth_player_name}','${auth_uuid}'],'jvm':['-cp','${classpath}']}}
    (version / (name+'.json')).write_text(json.dumps(meta))
    runner = next(Path('native/libs').glob('HPCL-*.jar'))
    table = b''.join(map(field,[name,'1.20.5','Vanilla','local',':',':']))
    stub = Path(sys.argv[1]).read_bytes()
    table += struct.pack('>IIIQ',1,21,2,len(stub))
    exe = folder / '兼容 测试.exe'
    with exe.open('wb') as out:
        out.write(stub)
        for file, payload in [('HPCL.jar',runner.read_bytes()),('modpack.mrpack',b'cached test')]:
            table += field(file)+struct.pack('>Q',len(payload))+hashlib.sha256(payload).digest()
            out.write(payload)
        out.write(table+hashlib.sha256(table).digest()+struct.pack('>Q',len(table))+b'HPCLW71!')
    for user in ('Player123','Test_456'):
        result = folder / (user+'.txt')
        proc = subprocess.Popen([str(exe)],env=dict(os.environ,HPCL_TEST_OUTPUT=str(result)))
        try:
            for _ in range(100):
                window=ui.FindWindowW('#32770',name)
                if window: break
                time.sleep(.1)
            assert window
            edit=ui.GetDlgItem(window,105)
            value=c.create_unicode_buffer(user)
            assert ui.SendMessageW(edit,0x000c,0,c.addressof(value))
            actual=c.create_unicode_buffer(64)
            ui.SendMessageW(edit,0x000d,len(actual),c.addressof(actual))
            assert actual.value==user
            ui.PostMessageW(window,0x111,1,0)
            for _ in range(170):
                if proc.poll() is not None: break
                if ui.FindWindowW('#32770',name) and ui.GetDlgItem(window,114) and ui.IsWindowVisible(w.HWND(ui.GetDlgItem(window,114))): break
                time.sleep(.2)
            if proc.poll() is None or not result.exists():
                buf=c.create_unicode_buffer(256)
                ui.SendMessageW(ui.GetDlgItem(window,109),0x000d,len(buf),c.addressof(buf))
                print('Native status',buf.value)
                subprocess.run(['powershell','-NoProfile','-Command','Get-Process java,javaw -ErrorAction SilentlyContinue | Select ProcessName,MainWindowTitle; if (Get-Process java -ErrorAction SilentlyContinue) { jps -l }'])
                cache = Path(os.environ['LOCALAPPDATA']) / 'HPCL' / 'Compat'
                import re
                for log in cache.rglob('*.log'):
                    print(log.name)
                    for line in log.read_text(errors='ignore').splitlines():
                        if re.search(r'token|access[_ -]?key|client[_ -]?id|authorization|password|cookie|launch command|command line',line,re.I): continue
                        if any(x in line for x in ('Exception','ERROR','WARN','@.game.','@.download.', '@.java.','@.launch.','main class','Probe','exit code')):
                            print(re.sub(r'[A-Za-z0-9_-]{28,}', '[redacted]',line[:200]))
                raise RuntimeError('Direct launch failed, probe executed='+str(result.exists()))
            assert proc.returncode==0
            expected=uuid.UUID(bytes=hashlib.md5(('OfflinePlayer:'+user).encode()).digest(),version=3)
            assert user+','+expected.hex in result.read_text().replace('-','')
            print('PASS: one click, real Java launch, synthetic version, UUID',user)
        finally:
            if proc.poll() is None:
                subprocess.run(['taskkill','/F','/T','/PID',str(proc.pid)])

with tempfile.TemporaryDirectory(prefix='中文 路径 & ') as directory:
    test(Path(directory), False)
    if '--large' in sys.argv:
        try:
            test(Path(directory), True)
        except OSError as exc:
            if getattr(exc, 'winerror', None) != 193:
                raise
            print('LIMIT: Windows rejects >4 GiB PE; exporter must refuse this size.')
    if '--direct' in sys.argv:
        direct(Path(directory))
