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

with tempfile.TemporaryDirectory(prefix='中文 路径 & ') as directory:
    test(Path(directory), False)
    if '--large' in sys.argv:
        try:
            test(Path(directory), True)
        except OSError as exc:
            if getattr(exc, 'winerror', None) != 193:
                raise
            print('LIMIT: Windows rejects >4 GiB PE; exporter must refuse this size.')
