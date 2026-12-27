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

ui.IsWindowEnabled.argtypes=[w.HWND]
ui.IsWindowVisible.argtypes=[w.HWND]
import os, uuid, shutil
with tempfile.TemporaryDirectory(prefix='中文 游戏 & ') as base:
    exe=Path(base)/'26.2-Fabric 0.19.3.exe'
    shutil.copyfile(sys.argv[1],exe)
    data=exe.read_bytes()
    assert data.endswith(b'HPCLD03!') and b'HPCL.jar' not in data and b'HPCL.exe' not in data
    assert b'org.jackhuang.hmcl.Main' not in data and b'sample.GameProbe' in data
    result=Path(base)/'result.txt'
    bundled = Path(sys.argv[1]).name == 'bundled.exe'
    for i,name in enumerate(('User_1',) if bundled else ('User_1','User_2')):
        result.unlink(missing_ok=True)
        proc=subprocess.Popen([str(exe)],env=dict(os.environ,PROBE_RESULT=str(result)))
        try:
            for _ in range(160):
                hwnd=ui.FindWindowW('#32770','独立游戏 26.2')
                pid=w.DWORD()
                if hwnd:
                    ui.GetWindowThreadProcessId(hwnd,c.byref(pid))
                    if pid.value==proc.pid:break
                time.sleep(.05)
            else: raise RuntimeError('native dialog missing')
            edit=ui.GetDlgItem(hwnd,105)
            assert edit
            buf=c.create_unicode_buffer(512)
            ui.SendMessageW(edit,13,len(buf),c.addressof(buf))
            if i:assert buf.value=='User_1'
            value=c.create_unicode_buffer(name)
            assert ui.SendMessageW(edit,12,0,c.addressof(value))
            ui.SendMessageW(edit,13,len(buf),c.addressof(buf))
            assert buf.value==name
            ui.SendMessageW(ui.GetDlgItem(hwnd,106),0xf1,1,0)
            combo=ui.GetDlgItem(hwnd,107)
            browse=ui.GetDlgItem(hwnd,108)
            start=ui.GetDlgItem(hwnd,1)
            assert ui.SendMessageW(combo,0x146,0,0)==(3 if bundled else 2)
            assert ui.SendMessageW(combo,0x147,0,0)==0
            assert not ui.IsWindowVisible(browse)
            if i:
                for index in (1,0):
                    ui.SendMessageW(combo,0x14e,index,0)
                    ui.SendMessageW(hwnd,0x111,107+(1<<16),combo)
                    assert bool(ui.IsWindowVisible(browse))==bool(index)
            for _ in range(500):
                if ui.IsWindowEnabled(start):break
                time.sleep(.05)
            ui.GetWindowTextW(ui.GetDlgItem(hwnd,109),buf,len(buf))
            print(buf.value)
            assert ui.IsWindowEnabled(start)
            assert ('包内 Java 25' if bundled else '本机 Java 25') in buf.value
            ui.PostMessageW(hwnd,0x111,1,0)
            try: assert proc.wait(35)==0
            except subprocess.TimeoutExpired:
                ui.GetWindowTextW(ui.GetDlgItem(hwnd,109),buf,len(buf))
                raise RuntimeError(buf.value)
            expected=uuid.UUID(bytes=hashlib.md5(('OfflinePlayer:'+name).encode()).digest(),version=3)
            assert result.read_text()==name+','+expected.hex
            print('PASS native prompt, one click, game class, classpath, arguments, offline UUID, no JavaFX',i+1)
        finally:
            if proc.poll() is None:proc.kill();proc.wait()
