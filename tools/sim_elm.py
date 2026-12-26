"""Pretend ELM327 on port 35000. Commands on stdin or /tmp-style control file argv[1]: 'turn 0|1|2', 'lights 0|1'."""
import socket, sys, threading, time, os
ctl = sys.argv[1]; st = {'turn': 0, 'lights': 0}
def poll():
    while True:
        try:
            for l in open(ctl): k, v = l.split(); st[k] = int(v)
        except (OSError, ValueError): pass
        time.sleep(.2)
threading.Thread(target=poll, daemon=True).start()
s = socket.socket(); s.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1); s.bind(('127.0.0.1', 35000)); s.listen(1)
def client(c):
    buf = b''
    while True:
        d = c.recv(64)
        if not d: return
        buf += d
        while b'\r' in buf:
            cmd, buf = buf.split(b'\r', 1); print(cmd.decode(), flush=True)
            if cmd != b'ATMA': c.sendall(b'OK\r\r>'); continue
            n = 0
            while True:
                b = {0: 0x30, 1: 0x10, 2: 0x20}[st['turn']]; l = 0x20 if st['lights'] else 0
                c.sendall(f'614000000{b:02X}00000000\r622000000{l:02X}00000000\r'.encode()); n += 1; time.sleep(.5)
                if n % 20 == 0: c.sendall(b'BUFFER FULL\r\r>'); break
while True:
    c, _ = s.accept()
    try: client(c)
    except OSError: pass
