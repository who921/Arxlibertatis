# AKAR MASALAH FONT (teks jadi kotak penuh) - dua lapis perbaikan, keduanya khusus GLES1:
#
# 1) Tekstur tanpa mipmap (atlas font) memakai GL_TEXTURE_MAX_LEVEL=0 supaya "complete" walau
#    min filter default GL = NEAREST_MIPMAP_LINEAR. GLES 1.1 TIDAK punya GL_TEXTURE_MAX_LEVEL,
#    jadi tekstur INCOMPLETE -> texturing mati -> glyph digambar sebagai kotak warna vertex.
#    Arx mengira min filter-nya sudah NEAREST (state tercatat di GLTexture::create), jadi tidak
#    pernah menyetelnya. Solusi: set MIN_FILTER=GL_NEAREST eksplisit untuk tekstur tanpa mipmap.
#
# 2) Atlas font berformat A8 (GL_ALPHA). Banyak driver GLES1 (PowerVR/Mali, emulasi di atas GLES2)
#    salah menangani GL_ALPHA + GL_COMBINE. Solusi: ubah A8 jadi L8A8 (luminance=255, alpha=glyph).
#    Hasil render identik karena RGB teks berasal dari warna vertex.
p = "src/graphics/opengl/GLTexture.cpp"
s = open(p).read()

# ---- (1) MIN_FILTER ----
if "ARX_ES_MINFILTER" in s:
    print("GLTexture.cpp: MIN_FILTER sudah dipatch, dilewati")
else:
    old = "\t\tglTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAX_LEVEL, 0);\n"
    assert s.count(old) == 1, "pola MAX_LEVEL tidak cocok persis 1x"
    new = old + ("\t\t// ARX_ES_MINFILTER: GLES1 tidak punya GL_TEXTURE_MAX_LEVEL -> pastikan tekstur complete\n"
                 "\t\tglTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);\n")
    s = s.replace(old, new)
    print("GLTexture.cpp dipatch: MIN_FILTER=GL_NEAREST utk tekstur tanpa mipmap")

# ---- (2) A8 -> L8A8 (sementara; dipulihkan di akhir upload() karena atlas font di-upload ulang
#      tiap ada glyph baru dan PackedTexture menyalin glyph A8 ke m_image) ----
if "ARX_ES_A8" in s:
    print("GLTexture.cpp: A8->L8A8 sudah dipatch, dilewati")
else:
    anchor = "\tif(!renderer->hasBGRTextureTransfer()\n"
    assert s.count(anchor) == 1, "anchor BGR tidak cocok persis 1x"
    block = (
        "\t#if defined(__ANDROID__) // ARX_ES_A8: A8 -> L8A8 sementara\n"
        "\tImage es_originalImage;\n"
        "\tbool es_convertedA8 = false;\n"
        "\tif(getFormat() == Image::Format_A8) {\n"
        "\t\tes_originalImage = m_image;\n"
        "\t\tes_convertedA8 = true;\n"
        "\t\tImage converted;\n"
        "\t\tconverted.create(m_image.getWidth(), m_image.getHeight(), Image::Format_L8A8);\n"
        "\t\tconst unsigned char * input = m_image.getData();\n"
        "\t\tconst unsigned char * end = input + m_image.getWidth() * m_image.getHeight();\n"
        "\t\tunsigned char * output = converted.getData();\n"
        "\t\tfor(; input != end; input++) {\n"
        "\t\t\t*output++ = 255;\n"
        "\t\t\t*output++ = *input;\n"
        "\t\t}\n"
        "\t\tm_image = converted;\n"
        "\t\tm_format = Image::Format_L8A8;\n"
        "\t}\n"
        "\t#endif\n"
        "\t\n"
    )
    s = s.replace(anchor, block + anchor)
    tail = "\t}\n\t\n}\n\nvoid GLTexture::destroy() {"
    assert s.count(tail) == 1, "akhir upload() tidak cocok persis 1x"
    restore = (
        "\t}\n\t\n"
        "\t#if defined(__ANDROID__) // ARX_ES_A8: pulihkan A8 untuk upload/copy berikutnya\n"
        "\tif(es_convertedA8) {\n"
        "\t\tm_image = es_originalImage;\n"
        "\t\tm_format = Image::Format_A8;\n"
        "\t}\n"
        "\t#endif\n"
        "\t\n}\n\nvoid GLTexture::destroy() {"
    )
    s = s.replace(tail, restore)
    print("GLTexture.cpp dipatch: A8 -> L8A8 sementara (Android)")

open(p, "w").write(s)
