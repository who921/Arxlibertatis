p = "src/graphics/opengl/GLTexture.cpp"
s = open(p).read()
if "A8 -> L8A8" in s:
    print("GLTexture.cpp sudah dipatch, dilewati")
else:
    anchor = "\tGLint internalUnsized, internalSized;"
    assert s.count(anchor) == 1, "anchor GLTexture.cpp tidak cocok persis 1x"
    patch = (
        "\t// A8 -> L8A8 (workaround driver GLES1 yang salah menangani GL_ALPHA)\n"
        "\tif(!renderer->hasIntensityTextures() && getFormat() == Image::Format_A8\n"
        "\t   && getStoredSize() == getSize()) {\n"
        "\t\tImage convertedA;\n"
        "\t\tconvertedA.create(size_t(getStoredSize().x), size_t(getStoredSize().y), Image::Format_L8A8);\n"
        "\t\tunsigned char * inA = m_image.getData();\n"
        "\t\tunsigned char * endA = inA + size_t(getStoredSize().x) * size_t(getStoredSize().y);\n"
        "\t\tunsigned char * outA = convertedA.getData();\n"
        "\t\tfor(; inA != endA; inA++) {\n"
        "\t\t\t*outA++ = 255;\n"
        "\t\t\t*outA++ = *inA;\n"
        "\t\t}\n"
        "\t\tm_image = convertedA;\n"
        "\t\tm_format = Image::Format_L8A8;\n"
        "\t}\n\t\n"
    )
    open(p, "w").write(s.replace(anchor, patch + anchor))
    print("GLTexture.cpp dipatch: A8 -> L8A8")
