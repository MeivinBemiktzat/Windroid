; Engine test: a DOS program (16-bit .COM) run by DOSBox. Writes WDDOS.LOG and exits.
; Build: nasm -f bin -o wddos.com wddos.asm
org 100h
    mov ah, 3Ch          ; create file
    xor cx, cx
    mov dx, fname
    int 21h
    jc fail
    mov bx, ax
    mov ah, 40h          ; write
    mov cx, msglen
    mov dx, msg
    int 21h
    mov ah, 3Eh          ; close
    int 21h
    mov ax, 4C00h
    int 21h
fail:
    mov ax, 4C01h
    int 21h
fname db "WDDOS.LOG", 0
msg   db "PASS dos.program", 13, 10
msglen equ $ - msg
