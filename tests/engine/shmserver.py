"""Host stand-in for Windroid/Winlator's Android SysV shared-memory server
(protocol of glibc_patches/android_sysvshm.c): 5-byte requests
[code:u8][arg:i32]; 0=SHMGET(size)->i32 id, 1=GET_FD(id)->fd via SCM_RIGHTS, 2=DELETE(id)."""
import os, socket, struct, sys, threading, array
path = sys.argv[1]
try: os.unlink(path)
except FileNotFoundError: pass
srv = socket.socket(socket.AF_UNIX, socket.SOCK_STREAM); srv.bind(path); srv.listen(64)
mems, lock, nxt = {}, threading.Lock(), [1]
def handle(c):
    with c:
        while True:
            req = c.recv(5, socket.MSG_WAITALL)
            if len(req) < 5: return
            code, arg = req[0], struct.unpack('<i', req[1:])[0]
            if code == 0:
                fd = os.memfd_create('sysvshm'); os.ftruncate(fd, arg)
                with lock: i = nxt[0]; nxt[0] += 1; mems[i] = fd
                c.sendall(struct.pack('<i', i))
            elif code == 1:
                fd = mems.get(arg, -1)
                c.sendmsg([b'\0'], [(socket.SOL_SOCKET, socket.SCM_RIGHTS, array.array('i', [fd]))] if fd >= 0 else [])
            elif code == 2:
                with lock: fd = mems.pop(arg, None)
                if fd is not None: os.close(fd)
while True:
    c, _ = srv.accept(); threading.Thread(target=handle, args=(c,), daemon=True).start()
