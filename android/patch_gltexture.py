# AKAR MASALAH FONT (teks jadi kotak penuh):
# Tekstur tanpa mipmap (atlas font, flags=0) memakai GL_TEXTURE_MAX_LEVEL=0 supaya "complete"
# walau min filter default GL = NEAREST_MIPMAP_LINEAR. GLES 1.1 TIDAK punya GL_TEXTURE_MAX_LEVEL,
# jadi perintah itu gagal dan tekstur jadi INCOMPLETE -> tekstur dianggap mati -> glyph digambar
# sebagai kotak warna vertex. Arx juga mengira min filter-nya sudah NEAREST (state tercatat),
# jadi teks (FilterNearest) tidak pernah menyetelnya. Solusi: set MIN_FILTER=GL_NEAREST eksplisit
# untuk tekstur tanpa mipmap (sama dengan state yang dicatat Arx).
p = "src/graphics/opengl/GLTexture.cpp"
s = open(p).read()
if "ARX_ES_MINFILTER" in s:
    print("GLTexture.cpp sudah dipatch, dilewati")
else:
    old = "\t\tglTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAX_LEVEL, 0);\n"
    assert s.count(old) == 1, "pola MAX_LEVEL tidak cocok persis 1x"
    new = old + ("\t\t// ARX_ES_MINFILTER: GLES1 tidak punya GL_TEXTURE_MAX_LEVEL -> pastikan tekstur complete\n"
                 "\t\tglTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);\n")
    open(p, "w").write(s.replace(old, new))
    print("GLTexture.cpp dipatch: MIN_FILTER=GL_NEAREST utk tekstur tanpa mipmap")
