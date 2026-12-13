import re
p = "src/platform/Thread.cpp"
s = open(p).read()
if "vmrs r0, FPSCR" not in s:
    print("Thread.cpp sudah dipatch / pola lama tidak ada, dilewati")
else:
    pat = re.compile(r'asm volatile\(\s*"vmrs r0, FPSCR[^;]*?\);', re.S)
    new = ('unsigned int fpscr;\n'
           '\tasm volatile(\n'
           '\t\t"vmrs %0, fpscr \\n"\n'
           '\t\t"orr %0, %0, #0x1000000 \\n"\n'
           '\t\t"vmsr fpscr, %0 \\n"\n'
           '\t\t: "=&r"(fpscr)\n'
           '\t);')
    s, n = pat.subn(lambda m: new, s)
    assert n == 1, "pola asm FPSCR tidak ditemukan persis 1x (n=%d)" % n
    open(p, "w").write(s)
    print("Thread.cpp dipatch: FPSCR pakai register scratch compiler")
