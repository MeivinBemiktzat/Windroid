# Environment of the engine process (mirrors GuestProgramLauncherComponent / XServerDisplayActivity).
R=/data/data/com.windroid/files/rootfs
export HOME=$R/home/xuser USER=xuser TMPDIR=$R/tmp DISPLAY=${DISPLAY:-:0}
export PATH=$R/opt/wine/bin:$R/usr/local/bin:$R/usr/bin:/usr/bin:/bin
export LD_LIBRARY_PATH=$R/usr/lib
export BOX64_LD_LIBRARY_PATH=$R/lib/x86_64-linux-gnu
export BOX64_NOBANNER=1 BOX64_DYNAREC=1 BOX64_DYNACACHE=0 BOX64_RCFILE=$R/etc/config.box64rc
export WINEPREFIX=$R/home/xuser/.wine WINEDEBUG=-all WINEESYNC=0
export ANDROID_SYSVSHM_SERVER=$R/tmp/.sysvshm/SM0
# Hebrew locale (from the overlay) only for the engine, as the app sets LC_ALL for Wine.
wine() { LC_ALL=he_IL.UTF-8 "$R/usr/local/bin/box64" "$R/opt/wine/bin/wine" "$@"; }
