# The disc's boot loader: one copy, then the game.
    .section .boot, "ax"
    .globl _start
_start:
    lis 6, init@ha;  addi 6, 6, init@l;  stw 6, 0(3)
    lis 6, load@ha;  addi 6, 6, load@l;  stw 6, 0(4)
    lis 6, close@ha; addi 6, 6, close@l; stw 6, 0(5)
init:
    blr
load:
    lis 6, done@ha; lwz 7, done@l(6); cmpwi 7, 0; bne 1f
    li 7, 1; stw 7, done@l(6)
    lis 7, 0x8000; ori 7, 7, 0x4000; stw 7, 0(3)
    lis 7, 1; stw 7, 0(4)
    lis 7, 1; stw 7, 0(5)
    li 3, 1
    blr
1:  li 3, 0
    blr
close:
    lis 3, 0x8000; ori 3, 3, 0x4000
    blr
done: .long 0

    .section .entry, "ax"
    lis 1, 0x8050
    li 0, 0
    stwu 0, -16(1)
    b game
