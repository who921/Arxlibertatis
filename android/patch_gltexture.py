# Font glyph atlas = tekstur A8 (GL_ALPHA). Banyak driver GLES1 menangani GL_ALPHA dengan salah.
# Upload ke GPU sebagai L8A8 (luminance=255, alpha=glyph). Image asli di RAM TETAP A8,
# supaya glyph baru masih bisa disisipkan ke atlas (sebelumnya format RAM ikut berubah).
p = "src/graphics/opengl/GLTexture.cpp"
s = open(p).read()
if "uploadLA" in s:
    print("GLTexture.cpp sudah dipatch, dilewati")
else:
    a1 = "\tGLint internal = renderer->hasSizedTextureFormats() ? internalSized : internalUnsized;\n"
    a2 = "GL_UNSIGNED_BYTE, m_image.getData());"
    assert s.count(a1) == 1, "anchor 1 GLTexture.cpp tidak cocok"
    assert s.count(a2) == 1, "anchor 2 GLTexture.cpp tidak cocok"
    patch = (
        "\t\n"
        "\t// A8 -> L8A8 hanya untuk upload GL (workaround driver GLES1)\n"
        "\tImage uploadLA;\n"
        "\tbool useLA = false;\n"
        "\tif(!renderer->hasIntensityTextures() && getFormat() == Image::Format_A8\n"
        "\t   && getStoredSize() == getSize()) {\n"
        "\t\tconst size_t pixelsLA = size_t(getStoredSize().x) * size_t(getStoredSize().y);\n"
        "\t\tuploadLA.create(size_t(getStoredSize().x), size_t(getStoredSize().y), Image::Format_L8A8);\n"
        "\t\tconst unsigned char * inLA = m_image.getData();\n"
        "\t\tunsigned char * outLA = uploadLA.getData();\n"
        "\t\tfor(size_t i = 0; i < pixelsLA; i++) {\n"
        "\t\t\t*outLA++ = 255;\n"
        "\t\t\t*outLA++ = inLA[i];\n"
        "\t\t}\n"
        "\t\tinternal = GL_LUMINANCE_ALPHA;\n"
        "\t\tformat = GL_LUMINANCE_ALPHA;\n"
        "\t\tuseLA = true;\n"
        "\t}\n"
    )
    s = s.replace(a1, a1 + patch)
    s = s.replace(a2, "GL_UNSIGNED_BYTE, useLA ? uploadLA.getData() : m_image.getData());")
    open(p, "w").write(s)
    print("GLTexture.cpp dipatch: upload A8 sebagai L8A8")
