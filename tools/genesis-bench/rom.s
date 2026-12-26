| Homebrew stress and event test ROM. Original code, no game data.
| Lays out objects at the RAM addresses the Sonic 2 disassembly gives, and
| keeps its own ground-truth counts at 0xFF0000.
	.text
	.org 0
	.long 0xFFFFFE00, start
	.rept 26
	.long err
	.endr
	.long hint, err, vint, err
	.rept 32
	.long err
	.endr
	.org 0x100
	.ascii "SEGA MEGA DRIVE (C)TEST 2026.DEC"
	.ascii "PHASE 0 BENCH                                   "
	.ascii "PHASE 0 BENCH                                   "
	.ascii "GM 00000000-00"
	.word 0
	.ascii "J               "
	.long 0,0x1FFFF,0xFF0000,0xFFFFFF
	.org 0x1F0
	.ascii "JUE             "
	.org 0x200
err:	rte
hint:	rte
vint:	addq.l #1,0xFFFF0000.l
	rte
	.equ TRUTH_KILL,0xFFFF0004
	.equ TRUTH_DECOY,0xFFFF0006
	.equ OBJ,0xFFFFB000
start:	move.w #0x2700,%sr
	move.b 0xA10001,%d0
	andi.b #15,%d0
	beq 1f
	move.l 0x100.w,0xA14000
1:	lea 0xC00004,%a4
	lea 0xC00000,%a5
	tst.w (%a4)
	lea vdp(%pc),%a0
	moveq #18,%d0
2:	move.w (%a0)+,(%a4)
	dbra %d0,2b
	lea 0xFFFF0000,%a0
	move.w #0x3FFF,%d0
3:	clr.l (%a0)+
	dbra %d0,3b
| fill VRAM with a pattern
	move.l #0x40000000,(%a4)
	move.w #0x7FFF,%d0
	moveq #0,%d1
4:	move.w %d1,(%a5)
	addi.w #0x1357,%d1
	dbra %d0,4b
	move.l #0xC0000000,(%a4)
	moveq #63,%d0
5:	move.w %d0,%d1
	mulu #0x0222,%d1
	move.w %d1,(%a5)
	dbra %d0,5b
| 112 objects: id 0x4B, respawn index = slot
	lea OBJ+0x400,%a0
	moveq #1,%d0
6:	move.b #0x4B,(%a0)
	move.b #2,0x24(%a0)
	move.b %d0,0x23(%a0)
	lea 0x40(%a0),%a0
	addq.w #1,%d0
	cmpi.w #100,%d0
	bne 6b
	move.b #0x0C,GMODE
	move.w #0x2000,%sr
	moveq #0,%d7
main:	move.l 0xFFFF0000.l,%d6
7:	cmp.l 0xFFFF0000.l,%d6
	beq 7b
	addq.w #1,%d7
| DMA sprite table from RAM
	move.w #0x8F02,(%a4)
	move.l #0x94019340,(%a4)
	move.l #0x96CC9500,(%a4)
	move.w #0x977F,(%a4)
	move.l #0x78000083,(%a4)
	move.l #0x7C000003,(%a4)
	move.w %d7,(%a5)
	move.w %d7,(%a5)
| object update: maths, sprite build
	lea OBJ+0x400,%a0
	lea 0xFFFF9800,%a1
	move.w #99,%d5
8:	tst.b (%a0)
	beq 9f
	move.w 8(%a0),%d0
	add.w %d5,%d0
	move.w %d0,8(%a0)
	move.w %d0,%d1
	muls %d7,%d1
	asr.l #6,%d1
	move.w %d1,0xC(%a0)
	cmpi.w #20,%d5
	blt 9f
	andi.w #0xFF,%d1
	addi.w #128,%d1
	move.w %d1,(%a1)+
	move.w #0x0F00,%d1
	move.b %d5,%d1
	subi.b #20,%d1
	move.w %d1,(%a1)+
	move.w %d5,(%a1)+
	andi.w #0x1FF,%d0
	move.w %d0,(%a1)+
9:	lea 0x40(%a0),%a0
	dbra %d5,8b
| extra load, about the rest of a busy frame
	lea 0xFFFF0100,%a0
	move.w #1500,%d0
10:	move.l (%a0),%d1
	rol.l #3,%d1
	add.l %d7,%d1
	move.l %d1,(%a0)+
	dbra %d0,10b
| events: one kill every 32 frames, in place, routine 0
	move.w %d7,%d0
	andi.w #31,%d0
	bne 11f
	move.w %d7,%d0
	lsr.w #5,%d0
	cmpi.w #60,%d0
	bhs 11f
	lsl.w #6,%d0
	lea OBJ+0x400,%a0
	adda.w %d0,%a0
	move.b #0x27,(%a0)
	move.b #0,0x24(%a0)
	addq.w #1,TRUTH_KILL
| decoys on frame 16 of 32: monitor explosion in a new slot, plus a despawn
11:	move.w %d7,%d0
	andi.w #31,%d0
	cmpi.w #16,%d0
	bne 12f
	lea OBJ+0x1D00,%a0
	eori.b #0x27,(%a0)
	move.b #2,0x24(%a0)
	lea OBJ+0x1C00,%a0
	eori.b #0x4B,(%a0)
	addq.w #1,TRUTH_DECOY
12:	bra main
	.equ GMODE,0xFFFFF600
vdp:	.word 0x8004,0x8174,0x8230,0x832C,0x8407,0x857C,0x8600,0x8700,0x8800,0x8900,0x8AFF,0x8B00,0x8C81,0x8D3E,0x8E00,0x8F02,0x9001,0x9100,0x9200
	.org 0x1FFFE
	.word 0
