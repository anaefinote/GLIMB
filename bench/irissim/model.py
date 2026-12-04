# Iris Xe (ADL GT2, 96 EUs) bloom-chain model.
# Instruction counts: Mesa's Intel compiler (SIMD16 code, one thread = 16 pixels), dynamic per pixel group.
# Cost per SIMD16 thread: ALU 2 cycles/instr (8-wide FPU), extended math (exp2/log2/inv) 8 cycles, control 1.
EU, GHZ, PX = 96, 1.25, 3840*2160
THREADS = PX/16
def thread(alu, math, ctl): return 2*alu + 8*math + ctl
# loop trip: 13 taps (radius 6); the MAXR loop also runs 63 compare/branch iterations
v = {
 # name: (extract (alu,math,ctl), blur (alu,math,ctl), bytes/px extract, bytes/px blur, sampler cost per tap (64-bit texel = 2, 32-bit = 1))
 "RGBA16F reference (today)":     ((16,0,2),  (12+63*4+13*5+6,       1, 2+63*3+13*2+1), 16, 16, 2),
 "RGBA16F, tight loop":           ((16,0,2),  (12+13*8+1+7,          1, 2+14*1+13*3+1), 16, 16, 2),
 "RxGxBxA float (built today)":   ((58,2,10), (12+6+63*4+13*28+45,  16, 2+63*3+13*1+5+1), 12, 8, 1),
 "RxGxBxA float, tight loop":     ((58,2,10), (18+13*31+1+47,       16, 2+14*1+13*3+7), 12, 8, 1),
 "RxGxBxA integer, tight loop":   ((51,0,5), (12+13*25+1+49,        1, 2+14*1+13*3+6), 12, 8, 1),
}
def per_chain(e, b, be, bb, sc):
    alu = (thread(*e) + 6*thread(*b)) * THREADS / EU / (GHZ*1e9) * 1e3          # ms of ALU
    mem = (be + 6*bb) * PX                                                         # bytes
    smp = (1*2 + 6*13*sc) * PX                                                     # sampler work units (extract reads 16F)
    return alu, mem, smp
ref = per_chain(*v["RGBA16F reference (today)"])
MEASURED = 36.2
print(f"reference: ALU {ref[0]:.1f} ms of the measured {MEASURED} ms -> the rest is memory/sampler bound")
bw = ref[1]/(MEASURED/1e3)/1e9; sr = ref[2]/(MEASURED/1e3)
print(f"calibrated: memory {bw:.1f} GB/s effective, sampler {sr/1e9:.1f} G units/s\n")
print(f"{'variant':32} {'ALU ms':>7} {'mem ms':>7} {'smp ms':>7} {'chain ms':>9} {'chains/s':>9} {'vs today':>9}")
for n,(e,b,be,bb,sc) in v.items():
    alu,mem,smp = per_chain(e,b,be,bb,sc)
    m = mem/bw/1e9*1e3; s = smp/sr*1e3
    t = max(alu, m, s)
    print(f"{n:32} {alu:7.1f} {m:7.1f} {s:7.1f} {t:9.1f} {1000/t:9.1f} {MEASURED/t:8.2f}x")
