import sys,re
# print SIMD16 native code per basic block: ALU / extended-math / sampler sends / RT writes / control
txt=open(sys.argv[1]).read().split('\n')
start=[i for i,l in enumerate(txt) if l.startswith('SIMD16 shader')]
if not start: print("no SIMD16"); sys.exit()
i=start[0]; head=txt[i]; i+=1
blocks=[]; cur=None
while i<len(txt) and not txt[i].startswith('Native code'):
    l=txt[i]; i+=1
    m=re.match(r'\s+START (B\d+)',l)
    if m: cur={'b':m.group(1),'alu':0,'math':0,'samp':0,'rt':0,'ctl':0,'ops':[]}; blocks.append(cur); continue
    if cur is None or not l or l.startswith(' ') or l.startswith('LABEL') or l.startswith('   END'): continue
    op=l.split()[0]
    if op.startswith('(') : op=l.split()[1]
    base=op.split('(')[0].split('.')[0]
    if base in('send','sendc'):
        nxt=txt[i] if i<len(txt) else ''
        if 'sampler' in nxt or 'ld' in nxt: cur['samp']+=1
        else: cur['rt']+=1
    elif base=='math': cur['math']+=1
    elif base in('if','else','endif','while','do','break','cont','jmpi','halt','sync','nop'): cur['ctl']+=1
    else: cur['alu']+=1
    cur['ops'].append(base)
print(head[:70])
for b in blocks: print(f"  {b['b']:4} alu {b['alu']:3}  math {b['math']:2}  sampler {b['samp']}  rtwrite {b['rt']}  ctl {b['ctl']}")
