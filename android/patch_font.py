# Teks tampil sebagai kotak penuh = alpha dari tekstur glyph tidak terpakai.
# Pakai jalur Modulate biasa (sama dengan ikon/UI yang tampil benar) di Android,
# karena glyph sekarang diupload sebagai L8A8 (RGB putih) -> hasil warna sama persis.
p = "src/graphics/font/Font.cpp"
s = open(p).read()
if "ARX_ANDROID_FONT" in s:
    print("Font.cpp sudah dipatch, dilewati")
else:
    old = "\t\tGRenderer->GetTextureStage(0)->setColorOp(TextureStage::OpDisable);\n"
    assert s.count(old) == 1, "pola Font.cpp tidak cocok persis 1x"
    new = ("\t\t#if defined(__ANDROID__) // ARX_ANDROID_FONT\n"
           "\t\tGRenderer->GetTextureStage(0)->setColorOp(TextureStage::OpModulate);\n"
           "\t\t#else\n" + old +
           "\t\t#endif\n")
    open(p, "w").write(s.replace(old, new))
    print("Font.cpp dipatch")
