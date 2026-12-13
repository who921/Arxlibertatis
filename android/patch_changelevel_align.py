# FIX CRASH Resume / Load Game di ARM32 (SIGBUS BUS_ADRALN di ARX_CHANGELEVEL_Pop_IO).
#
# Penyebab: file save dibaca lewat reinterpret_cast<const struct *>(dat + pos). Struct save berformat
# packed, jadi `dat + pos` sering berakhir ganjil. Kode seperti
#     std::chrono::duration<float, std::milli>(as->aimtime)
# mengikat REFERENSI ke float di alamat ganjil itu; compiler mengira referensi float pasti rata dan
# memakai `vldr`, yang SELALU crash pada alamat tidak rata di ARM32 (flag -mno-unaligned-access tidak
# menolong karena compiler "yakin" alamatnya rata). Di x86/ARM64 tidak terlihat.
#
# Solusi: sebelum dipakai, setiap struct save disalin ke memori heap yang rata (ring 8 slot per tipe),
# sehingga semua referensi ke member-nya menunjuk alamat yang benar-benar rata.
import re
p = "src/scene/ChangeLevel.cpp"
s = open(p).read()
if "ARX_ALIGNED_SAVE" in s:
    print("ChangeLevel.cpp: sudah dipatch, dilewati")
else:
    helper = '''
// ARX_ALIGNED_SAVE: salin struct save ke memori rata (lihat android/patch_changelevel_align.py)
#include <cstring>
#include <memory>
template <typename T>
static const T * arxAlignedCopy(const char * src) {
	static thread_local std::unique_ptr<unsigned char[]> ring[8];
	static thread_local unsigned int next = 0;
	std::unique_ptr<unsigned char[]> & slot = ring[next++ % 8];
	if(!slot) {
		slot.reset(new unsigned char[sizeof(T)]);
	}
	std::memcpy(slot.get(), src, sizeof(T));
	return reinterpret_cast<const T *>(slot.get());
}
'''
    includes = list(re.finditer(r'^#include[^\n]*\n', s, re.M))
    assert includes, "tidak ada #include"
    end = includes[-1].end()
    s = s[:end] + helper + s[end:]

    pat = re.compile(r'reinterpret_cast<const (\w+) \*>\(dat \+ pos\)')
    skip = {"ARX_CHANGELEVEL_IO_INDEX"}      # array (diindeks idx_io[i]); isinya tidak berisi float
    count = 0
    def sub(m):
        global count
        if m.group(1) in skip:
            return m.group(0)
        count += 1
        return "arxAlignedCopy<%s>(dat + pos)" % m.group(1)
    s = pat.sub(sub, s)
    assert count >= 18, "terlalu sedikit pengganti: %d" % count
    open(p, "w").write(s)
    print("ChangeLevel.cpp dipatch: %d struct save disalin ke memori rata" % count)
