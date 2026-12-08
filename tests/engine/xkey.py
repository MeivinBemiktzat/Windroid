#!/usr/bin/env python3
"""Press and release one key by keysym name through XTest, with no modifiers.
xdotool may add a modifier (e.g. Alt+F5) when the keysym also sits on a higher level."""
import ctypes, ctypes.util, sys, time
x11 = ctypes.CDLL(ctypes.util.find_library("X11") or "libX11.so.6")
xtst = ctypes.CDLL(ctypes.util.find_library("Xtst") or "libXtst.so.6")
x11.XOpenDisplay.restype = ctypes.c_void_p
x11.XStringToKeysym.restype = ctypes.c_ulong
x11.XKeysymToKeycode.argtypes = [ctypes.c_void_p, ctypes.c_ulong]
xtst.XTestFakeKeyEvent.argtypes = [ctypes.c_void_p, ctypes.c_uint, ctypes.c_int, ctypes.c_ulong]
x11.XFlush.argtypes = [ctypes.c_void_p]
dpy = x11.XOpenDisplay(None)
if not dpy: sys.exit("cannot open display")
sym = x11.XStringToKeysym(sys.argv[1].encode())
kc = x11.XKeysymToKeycode(dpy, sym)
if not kc and sym:
    # Not on the keyboard (e.g. a Hebrew letter as Unicode keysym "U05D0"): map it to a spare key
    # code first, as Windroid's X server does for typed text (Keyboard.typeText).
    kc = 254
    syms = (ctypes.c_ulong * 1)(sym)
    x11.XChangeKeyboardMapping.argtypes = [ctypes.c_void_p, ctypes.c_int, ctypes.c_int, ctypes.c_void_p, ctypes.c_int]
    x11.XChangeKeyboardMapping(dpy, kc, 1, syms, 1)
    x11.XSync.argtypes = [ctypes.c_void_p, ctypes.c_int]; x11.XSync(dpy, 0); time.sleep(0.3)
if not kc: sys.exit("no keycode for " + sys.argv[1])
xtst.XTestFakeKeyEvent(dpy, kc, 1, 0); x11.XFlush(dpy); time.sleep(0.05)
xtst.XTestFakeKeyEvent(dpy, kc, 0, 0); x11.XFlush(dpy)
